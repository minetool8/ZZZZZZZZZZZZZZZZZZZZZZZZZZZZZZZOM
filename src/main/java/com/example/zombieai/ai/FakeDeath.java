package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.config.ZombieAIConfig;
import com.example.zombieai.net.FakeDeathPacket;
import com.example.zombieai.net.ZombieNet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Physics fake death on the SAME entity. A body hit that adds up to enough damage may (by chance) fell the zombie: it gets a PixelGore
 * ragdoll of its own body (joints, collision between its own parts and with the world), pushed away from the hit. The zombie stays alive
 * and is the same entity (same UUID, same data) all along; its AI is off and it is drawn from the ragdoll's part transforms
 * (see client.FakeDeathClient). After a while it gets up: the procedural get-up starts from the exact limb angles of the ragdoll.
 * A hit on the head never does this: the head path (and a kill through it) is the permanent one.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class FakeDeath {
    private FakeDeath() {}

    /** How a zombie came down (bits): they shape its fall, how long it lies and how it gets up (ProcPose reads them from the seed). */
    public static final int CTX_DAZED = 1, CTX_WINDED = 2, CTX_HURRIED = 4, CTX_RIGHT = 8, CTX_LEFT = 16;

    public static final String K_DOWN = "zombieai_fakedown";
    private static final String K_DMG = "zombieai_fdmg";

    private static final class State {
        Object rag;
        long start, wakeAt, maxAt, lastSent;
        float yaw;
        FakeDeathPacket begin;
        CorpseInfo.RagPose ref;   // the ragdoll right after its first tick (its parts have their poses by then; it has hardly turned yet)
        float scale;
        Vec3 c1;   // the ragdoll's centre when its reference pose was taken
        int pushed;
        int ctx;   // how it was hit (CTX_ flags): decides how long it lies and how it gets up
    }

    private static final Map<Mob, State> DOWN = new IdentityHashMap<>();

    /** A zombie that died as a ragdoll: its corpse (made by PixelGore a moment later) takes over the ragdoll. */
    private static final class Pending {
        ServerLevel level; Vec3 pos; Object rag; int tries = 12;
    }
    private static final java.util.List<Pending> PENDING = new java.util.ArrayList<>();

    public static boolean isDown(Mob m) { return DOWN.containsKey(m); }

    // ------------------------------------------------------------------------------------------ the trigger
    /** A body hit (not the head) on a zombie. Called from HeadHealth. */
    public static void onBodyHit(Mob mob, LivingHurtEvent event, HitReaction.Hit hit, float amount) {
        if (!ZombieAIConfig.FAKE_DEATH_ENABLED.get() || DOWN.containsKey(mob) || mob.getPersistentData().getBoolean("zombieai_rising")) return;
        if (!(mob.level() instanceof ServerLevel level) || !BodyHeal.available() || !CorpseInfo.fakeAvailable()) return;
        CompoundTag d = mob.getPersistentData();
        float total = d.getFloat(K_DMG) + amount;
        d.putFloat(K_DMG, total);
        if (total < ZombieAIConfig.FAKE_DEATH_DAMAGE.get()) return;
        if (mob.getRandom().nextDouble() >= ZombieAIConfig.FAKE_DEATH_CHANCE.get()) return;
        d.putFloat(K_DMG, 0.0F);

        // How it was hit decides how it goes down: the kind of weapon, where on the body, from which side, how hard.
        net.minecraft.world.damagesource.DamageSource src = event.getSource();
        Entity from = src.getEntity();
        boolean explosion = src.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
        boolean projectile = src.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile;
        boolean melee = !explosion && !projectile && from instanceof net.minecraft.world.entity.LivingEntity;
        double h = hit != null ? hit.h() : 0.5;                       // 0 feet .. 1 head
        double dx = from != null ? mob.getX() - from.getX() : mob.getRandom().nextGaussian();
        double dz = from != null ? mob.getZ() - from.getZ() : mob.getRandom().nextGaussian();
        if (explosion && src.getSourcePosition() != null) { dx = mob.getX() - src.getSourcePosition().x; dz = mob.getZ() - src.getSourcePosition().z; }
        double len = Math.max(1.0E-4, Math.hypot(dx, dz));
        double force = Math.min(1.0, amount / 14.0);
        double speed = 0.06 + 0.30 * force;
        double up = 0.05;
        if (explosion) { speed *= 1.8; up = 0.30 + 0.25 * force; }               // blown off its feet
        else if (melee) speed *= 0.6;                                            // a blow pushes less than a bullet punches
        if (h < 0.4) { speed *= 0.6; up += 0.10; }                               // hit low: the legs go from under it, it drops and tumbles
        else if (h < 0.75) speed *= 1.2;                                         // hit in the chest: thrown back
        int ctx = 0;
        if (explosion || amount >= 16.0F) ctx |= CTX_DAZED;
        if (h >= 0.4 && h < 0.75 && amount >= 5.0F) ctx |= CTX_WINDED;
        if (melee && amount < 6.0F) ctx |= CTX_HURRIED;
        if (hit != null && Math.abs(hit.lateral()) > 0.08) ctx |= hit.lateral() > 0.0 ? CTX_RIGHT : CTX_LEFT;
        // a hit off the middle of the body spins it (the further from the centre and the harder, the more)
        double side = hit != null ? Math.signum(hit.lateral()) : 0.0;
        final double spin = (side != 0.0 ? side : (mob.getRandom().nextBoolean() ? 1.0 : -1.0)) * (0.08 + 0.35 * Math.abs(h - 0.45) * (0.5 + force));
        final Vec3 vel = new Vec3(dx / len * speed, up, dz / len * speed);
        final int fctx = ctx;
        level.getServer().execute(() -> begin(mob, vel, spin, fctx));
    }

    // half sizes of the parts of a standing zombie (right, up, front), blocks
    private static final String[] PART_NAMES = {"HEAD", "TORSO", "RIGHT_ARM", "LEFT_ARM", "RIGHT_LEG", "LEFT_LEG"};
    private static final double[][] HALF = {{0.25, 0.25, 0.25}, {0.25, 0.375, 0.125}, {0.125, 0.375, 0.125}, {0.125, 0.375, 0.125}, {0.125, 0.375, 0.125}, {0.125, 0.375, 0.125}};

    /**
     * Which part of the lying ragdoll a line of fire meets first: 1 = the head (it wins a tie), 0 = the rest of the body, -1 = none.
     * The head is wherever the ragdoll's head is, not at the top of the hitbox.
     */
    public static int zone(Mob mob, Vec3 from, Vec3 to) {
        double[] t = trace(mob, from, to);
        return t == null ? -1 : (t[0] == 0 ? 1 : 0);
    }

    /** {part (0 head, 1 torso, 2/3 arms, 4/5 legs), distance from `from`} of the first part of the lying ragdoll the segment meets, or null. */
    private static double[] trace(Mob mob, Vec3 from, Vec3 to) {
        State st = DOWN.get(mob);
        if (st == null) return null;
        try {
            CorpseInfo.RagPose cur = CorpseInfo.poseOf(st.rag);
            double yr = Math.toRadians(st.yaw);
            Vec3[] base = {new Vec3(-Math.cos(yr), 0.0, -Math.sin(yr)), new Vec3(0.0, 1.0, 0.0), new Vec3(-Math.sin(yr), 0.0, Math.cos(yr))};
            double best = Double.MAX_VALUE;
            int part = -1;
            for (int i = 0; i < PART_NAMES.length; i++) {
                Vec3 c = cur.pos.get(PART_NAMES[i]);
                org.joml.Quaternionf q = cur.rot.get(PART_NAMES[i]), q0 = st.ref.rot.get(PART_NAMES[i]);
                if (c == null || q == null || q0 == null) continue;
                org.joml.Quaternionf d = new org.joml.Quaternionf(q).mul(new org.joml.Quaternionf(q0).invert());
                Vec3[] ax = new Vec3[3];
                for (int k = 0; k < 3; k++) {
                    org.joml.Vector3f v = d.transform(new org.joml.Vector3f((float) base[k].x, (float) base[k].y, (float) base[k].z));
                    ax[k] = new Vec3(v.x, v.y, v.z);
                }
                double sc = st.scale > 0.0F ? st.scale : 1.0;
                double t = obb(c, ax, new double[]{HALF[i][0] * sc + 0.03, HALF[i][1] * sc + 0.03, HALF[i][2] * sc + 0.03}, from, to);
                if (Double.isNaN(t)) continue;
                if (t < best - 0.06 || (i == 0 && t < best + 0.06)) { best = Math.min(best, t); part = i; }
            }
            return part < 0 ? null : new double[]{part, best};
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------ hits while down
    private static Vec3[][] rays(Mob mob, net.minecraft.world.damagesource.DamageSource src) {
        Entity direct = src.getDirectEntity(), owner = src.getEntity();
        if (direct instanceof net.minecraft.world.entity.projectile.Projectile proj) {
            Vec3 v = proj.getDeltaMovement(), p = proj.position();
            Vec3 eye = owner != null ? owner.getEyePosition() : null;
            Vec3 dir = v.lengthSqr() > 1.0E-6 ? v.normalize() : (eye != null ? mob.position().add(0.0, 0.3, 0.0).subtract(eye).normalize() : null);
            if (dir == null) return null;
            Vec3[] a = {p.subtract(dir.scale(8.0)), p.add(dir.scale(96.0))};
            Vec3[] b = eye != null ? new Vec3[]{eye, eye.add(owner.getLookAngle().scale(96.0))} : a;
            return new Vec3[][]{a, b};
        }
        if (owner instanceof net.minecraft.world.entity.LivingEntity att && (direct == owner || direct == null)) {
            Vec3 eye = att.getEyePosition();
            Vec3[] a = {eye, eye.add(att.getLookAngle().scale(8.0))};
            return new Vec3[][]{a, a};
        }
        return null;
    }

    /**
     * A hit on a fake-dead zombie is dealt with here, not by PixelGore's own hit code (that one maps the hit onto a STANDING body, so
     * the wound would land in the wrong place on a ragdoll): the part of the ragdoll that was hit is worked out, the hit point is carried
     * over to the same place on the standing body, and the wound is carved there. A hit on the head kills (permanently).
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingHurtEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !DOWN.containsKey(mob)) return;
        Vec3[][] rr = rays(mob, e.getSource());
        if (rr == null) return;   // fire, explosion, ...: handled as usual
        State st = DOWN.get(mob);
        double[] hit = null;
        Vec3[] ray = rr[0];
        hit = trace(mob, ray[0], ray[1]);
        if (hit == null) { ray = rr[1]; hit = trace(mob, ray[0], ray[1]); }
        if (hit == null) return;   // it missed the body: not a hit on it
        int part = (int) hit[0];
        Vec3 dir = ray[1].subtract(ray[0]).normalize();
        Vec3 world = ray[0].add(dir.scale(hit[1]));
        float amount = e.getAmount();
        try {
            // where on the standing body the same place is: its place in the part (undo the part's turn) put on the standing part
            String n = PART_NAMES[part];
            CorpseInfo.RagPose cur = CorpseInfo.poseOf(st.rag);
            org.joml.Quaternionf d = new org.joml.Quaternionf(cur.rot.get(n)).mul(new org.joml.Quaternionf(st.ref.rot.get(n)).invert());
            Vec3 rel = world.subtract(cur.pos.get(n));
            org.joml.Vector3f lv = new org.joml.Quaternionf(d).invert().transform(new org.joml.Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
            Vec3 refRel = st.ref.pos.get(n).subtract(st.c1);
            Vec3 standing = mob.position().add(0.0, 0.98, 0.0).add(refRel).add(lv.x, lv.y, lv.z);
            double radius = Math.min(5.0, (e.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile ? 1.6 + 0.10 * amount : 2.5 + 0.15 * amount));
            int removed = BodyHeal.carveAt(mob, BodyHeal.bodyOf(mob), standing, radius);
            if (mob.level() instanceof ServerLevel lv2) {
                lv2.sendParticles(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.55F, 0.0F, 0.02F), 1.1F), world.x, world.y, world.z, 10, 0.08, 0.08, 0.08, 0.03);
            }
            ZombieAIMod.LOGGER.info("[fakedeath] hit on {} of the ragdoll: {} voxels carved", n, removed);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            ZombieAIMod.LOGGER.error("[fakedeath] could not place the wound: {}", ex.toString());
        }
        e.setCanceled(true);   // dealt with: PixelGore's own handler would carve a standing body
        if (part == 0) {       // the head: it dies, and stays dead
            UndreadEvents.noteHeadHit(mob);
            mob.setHealth(0.0F);
            mob.die(e.getSource());
        }
    }


    /** Where the segment a->b enters an oriented box (centre c, axes ax, half sizes h), as a distance from a; NaN = no hit. */
    private static double obb(Vec3 c, Vec3[] ax, double[] h, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a), p = c.subtract(a);
        double tmin = 0.0, tmax = 1.0;
        for (int k = 0; k < 3; k++) {
            double e = ax[k].dot(p), f = ax[k].dot(d);
            if (Math.abs(f) > 1.0E-9) {
                double t1 = (e - h[k]) / f, t2 = (e + h[k]) / f;
                if (t1 > t2) { double x = t1; t1 = t2; t2 = x; }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return Double.NaN;
            } else if (Math.abs(e) > h[k]) {
                return Double.NaN;
            }
        }
        return tmin * d.length();
    }

    // ------------------------------------------------------------------------------------------ down
    /** The zombie falls as a ragdoll (the same entity). */
    public static boolean begin(Mob mob, Vec3 velocity, double spin) { return begin(mob, velocity, spin, 0); }

    public static boolean begin(Mob mob, Vec3 velocity, double spin, int ctx) {
        if (!(mob.level() instanceof ServerLevel level) || DOWN.containsKey(mob) || !mob.isAlive()) return false;
        try {
            Object body = BodyHeal.bodyOf(mob);
            if (body == null || !CorpseInfo.fakeAvailable()) return false;
            try { BodyHeal.trackParts(body, mob.getPersistentData()); } catch (ReflectiveOperationException | RuntimeException ignored) { }
            Vec3 center = new Vec3(mob.getX(), mob.getY() + 0.98, mob.getZ());
            float yaw = mob.yBodyRot;
            Object rag = CorpseInfo.newRagdoll(body, center, yaw, velocity, spin);
            if (rag == null) return false;
            // the first tick gives every part its pose; the pose after it is the reference (the ragdoll has not turned yet)
            Object[] first = CorpseInfo.tickRagdoll(rag, mob);
            Vec3 c1 = first != null ? (Vec3) first[0] : center;
            CompoundTag ref = CorpseInfo.encodePose(rag, c1);
            State st = new State();
            st.ctx = ctx;
            st.ref = CorpseInfo.poseOf(rag);
            st.c1 = c1;
            st.scale = (float) BodyBox.scaleOf(mob);
            ZombieAIMod.LOGGER.info("[fakedeath] standing pose of the ragdoll (offsets from its centre): {}", describe(st.ref, c1));
            st.rag = rag;
            st.yaw = yaw;
            long now = level.getGameTime();
            int min = ZombieAIConfig.FAKE_DEATH_MIN_SECONDS.get(), max = Math.max(min, ZombieAIConfig.FAKE_DEATH_MAX_SECONDS.get());
            st.start = now;
            double lie = (ctx & CTX_DAZED) != 0 ? 1.6 : (ctx & CTX_HURRIED) != 0 ? 0.55 : (ctx & CTX_WINDED) != 0 ? 1.2 : 1.0;   // stunned lies longer, a light knock gets up soon
            st.wakeAt = now + Math.round(20L * (min + mob.getRandom().nextInt(max - min + 1)) * lie);
            st.maxAt = now + Math.round(20L * max * lie) + 100L;
            st.begin = new FakeDeathPacket(mob.getId(), FakeDeathPacket.BEGIN, c1.x, c1.y, c1.z, ref.getInt("Mask"), ref.getIntArray("Data"),
                    mob.getX(), mob.getY(), mob.getZ(), yaw, (float) BodyBox.scaleOf(mob));
            DOWN.put(mob, st);
            mob.getPersistentData().putBoolean(K_DOWN, true);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.getNavigation().stop();
            mob.setTarget(null);
            send(mob, st.begin);
            ZombieAIMod.LOGGER.info("[fakedeath] a zombie falls as a ragdoll (same entity {}), up in {}-{} s", mob.getUUID(), min, max);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.error("[fakedeath] could not make the ragdoll: {}", e.toString());
            return false;
        }
    }

    /** If the ragdoll's box is inside blocks it is moved out (the simulation can leave a body in a wall): up first, then sideways. */
    private static void keepOutOfWalls(ServerLevel level, Mob mob, State st, Vec3 c, AABB b) throws ReflectiveOperationException {
        if (level.noCollision(mob, b)) return;
        if (st.pushed >= 12) return;
        double[][] tries = {{0, 0.12, 0}, {0, 0.25, 0}, {0, 0.45, 0}, {0.15, 0, 0}, {-0.15, 0, 0}, {0, 0, 0.15}, {0, 0, -0.15}, {0.3, 0.1, 0}, {-0.3, 0.1, 0}, {0, 0.1, 0.3}, {0, 0.1, -0.3}, {0, 0.8, 0}};
        for (double[] t : tries) {
            if (level.noCollision(mob, b.move(t[0], t[1], t[2]))) {
                CorpseInfo.shiftRagdoll(st.rag, c, t[0], t[1], t[2]);
                st.pushed++;
                ZombieAIMod.LOGGER.info("[fakedeath] the ragdoll was in a wall: moved out by ({}, {}, {})", t[0], t[1], t[2]);
                return;
            }
        }
    }

    /** For the log: is any part of the ragdoll inside a block (the simulation clips), and how far each part is from the torso. */
    private static void report(ServerLevel level, Mob mob, State st, AABB b) throws ReflectiveOperationException {
        CorpseInfo.RagPose cur = CorpseInfo.poseOf(st.rag);
        StringBuilder sb = new StringBuilder();
        int inside = 0;
        Vec3 torso = cur.pos.get("TORSO");
        for (Map.Entry<String, Vec3> en : cur.pos.entrySet()) {
            net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(en.getValue());
            boolean in = !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
            if (in) inside++;
            sb.append(en.getKey()).append(in ? "[IN BLOCK]" : "").append(torso != null ? String.format(java.util.Locale.ROOT, "(%.2f from torso) ", en.getValue().distanceTo(torso)) : " ");
        }
        ZombieAIMod.LOGGER.info("[fakedeath] check: box {}x{}x{}, {} part(s) inside blocks, parts: {}", String.format("%.2f", b.getXsize()), String.format("%.2f", b.getYsize()), String.format("%.2f", b.getZsize()), inside, sb);
    }

    private static String describe(CorpseInfo.RagPose p, Vec3 c) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Vec3> en : p.pos.entrySet()) {
            Vec3 o = en.getValue().subtract(c);
            sb.append(en.getKey()).append(String.format(java.util.Locale.ROOT, "(%.2f %.2f %.2f) ", o.x, o.y, o.z));
        }
        return sb.toString();
    }

    private static void send(Mob mob, FakeDeathPacket p) {
        ZombieNet.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob), p);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase == TickEvent.Phase.END && e.level instanceof ServerLevel lv0 && !PENDING.isEmpty()) {
            PENDING.removeIf(pd -> {
                if (pd.level != lv0) return false;
                Entity best = null;
                for (Entity c : lv0.getEntities((Entity) null, new AABB(pd.pos, pd.pos).inflate(4.0), CorpseInfo::isCorpse)) {
                    if (c.tickCount < 40 && (best == null || c.distanceToSqr(pd.pos) < best.distanceToSqr(pd.pos))) best = c;
                }
                if (best != null && CorpseInfo.giveRagdollToCorpse(best, pd.rag)) {
                    ZombieAIMod.LOGGER.info("[fakedeath] the corpse carries on from the ragdoll pose the zombie died in");
                    return true;
                }
                return --pd.tries <= 0;
            });
        }
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || DOWN.isEmpty()) return;
        long now = level.getGameTime();
        for (Map.Entry<Mob, State> en : new java.util.ArrayList<>(DOWN.entrySet())) {
            Mob mob = en.getKey();
            State st = en.getValue();
            if (mob.level() != level) continue;
            if (!mob.isAlive() || mob.isRemoved()) { release(mob, false); continue; }
            try {
                Object[] r = CorpseInfo.tickRagdoll(st.rag, mob);
                if (r != null) {
                    Vec3 c = (Vec3) r[0];
                    AABB b = (AABB) r[1];
                    mob.setPos(c.x, b.minY, c.z);
                    mob.setBoundingBox(b);
                    if ((Boolean) r[2] || now - st.lastSent >= 10L) {
                        CompoundTag pose = CorpseInfo.encodePose(st.rag, c);
                        send(mob, new FakeDeathPacket(mob.getId(), FakeDeathPacket.UPDATE, c.x, c.y, c.z, pose.getInt("Mask"), pose.getIntArray("Data"), 0, 0, 0, 0, 1));
                        st.lastSent = now;
                    }
                }
                if ((now - st.start) % 40L == 39L) send(mob, st.begin);   // for players that came into range meanwhile
                if (r != null && (now - st.start) % 8L == 7L) keepOutOfWalls(level, mob, st, (Vec3) r[0], (AABB) r[1]);
                if (r != null && (now - st.start) % 100L == 50L) report(level, mob, st, (AABB) r[1]);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                ZombieAIMod.LOGGER.error("[fakedeath] the ragdoll failed, the zombie stands up: {}", ex.toString());
                release(mob, true);
                continue;
            }
            mob.setDeltaMovement(0.0, 0.0, 0.0);
            mob.fallDistance = 0.0F;
            mob.setTarget(null);
            mob.getNavigation().stop();
            mob.setYRot(st.yaw); mob.yBodyRot = st.yaw; mob.yBodyRotO = st.yaw; mob.setYHeadRot(st.yaw); mob.yHeadRotO = st.yaw;
            boolean asleep = false;
            try { asleep = CorpseInfo.ragdollSleeping(st.rag); } catch (ReflectiveOperationException ignored) { }
            if ((now >= st.wakeAt && asleep) || now >= st.maxAt) {
                wake(mob, st);
            }
        }
    }

    /** It gets up: the ragdoll's limb angles in this tick are where the procedural get-up starts. */
    private static void wake(Mob mob, State st) {
        ServerLevel level = (ServerLevel) mob.level();
        int variant = RiseMath.PROC_BACK;
        float roll = 0.0F;
        float[] limbs = null;
        Vec3 hip = null;
        float yaw = st.yaw;
        int mask = 0;
        try {
            Object body = BodyHeal.bodyOf(mob);
            boolean lbk = false;
            try { mask = BodyHeal.limbMask(body, mob.getPersistentData()); } catch (ReflectiveOperationException | RuntimeException ignored) { }
            lbk = (mask & 12) != 0;   // a broken leg: it gets up the way a crawler does, on its arms, whatever the other leg can do
            CorpseInfo.Lying lay = CorpseInfo.measureFromCreation(mob, st.rag, st.ref, st.yaw, st.scale, lbk);
            if (lay != null && !lbk && !lay.down && mob.getRandom().nextFloat() < 0.35F) {
                // lying on its back it may also roll over onto its stomach first and push up from there (the roll-over is worked out from the pose, not played)
                CorpseInfo.Lying over = CorpseInfo.measureFromCreation(mob, st.rag, st.ref, st.yaw, st.scale, true);
                if (over != null) lay = over;
            }
            if (lay != null) {
                variant = lbk ? RiseMath.PROC_BROKEN : (lay.down ? RiseMath.PROC_FRONT : RiseMath.PROC_BACK);
                roll = lay.roll;
                limbs = lay.limbs;
                hip = lay.hip;
                yaw = lay.yaw;
            } else if (lbk) {
                variant = RiseMath.PROC_BROKEN;
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            ZombieAIMod.LOGGER.error("[fakedeath] could not read the ragdoll for the get-up: {}", ex.toString());
        }
        release(mob, true);
        com.example.zombieai.ai.UndreadEvents.startRise(mob, variant, roll, limbs, hip, yaw, mask | (st.ctx << 4));
        ZombieAIMod.LOGGER.info("[fakedeath] the zombie gets up from its ragdoll pose (variant {}, limbs {}, broken limbs mask {})", variant, limbs == null ? "NOT READ" : "read", Integer.toBinaryString(mask));
    }

    /** The ragdoll is gone: the zombie is an ordinary entity again (gravity back; the AI comes back when its get-up is over). */
    private static void release(Mob mob, boolean alive) {
        mob.setNoGravity(false);
        mob.getPersistentData().remove(K_DOWN);
        send(mob, FakeDeathPacket.end(mob.getId()));
        DOWN.remove(mob);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof Mob mob && DOWN.containsKey(mob) && mob.level() instanceof ServerLevel level) {
            // killed while down (a head kill is permanent): PixelGore makes the corpse now; it gets this ragdoll, so the body does not
            // stand up for a moment and fall again but lies on exactly as it was
            Pending pd = new Pending();
            pd.level = level; pd.pos = mob.position(); pd.rag = DOWN.get(mob).rag;
            PENDING.add(pd);
            release(mob, false);
        }
    }

    /** After a restart the ragdoll is gone: a zombie that was down simply stands again. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Mob mob)) return;
        if (mob.getPersistentData().getBoolean(K_DOWN) && !DOWN.containsKey(mob)) {
            mob.getPersistentData().remove(K_DOWN);
            mob.setNoGravity(false);
            if (!mob.getPersistentData().getBoolean("zombieai_rising")) mob.setNoAi(false);
        }
    }
}
