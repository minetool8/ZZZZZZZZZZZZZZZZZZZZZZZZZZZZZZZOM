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

    public static final String K_DOWN = "zombieai_fakedown";
    private static final String K_DMG = "zombieai_fdmg";

    private static final class State {
        Object rag;
        long start, wakeAt, maxAt, lastSent;
        float yaw;
        FakeDeathPacket begin;
        CorpseInfo.RagPose ref;   // the ragdoll right after its first tick (its parts have their poses by then; it has hardly turned yet)
        float scale;
    }

    private static final Map<Mob, State> DOWN = new IdentityHashMap<>();

    public static boolean isDown(Mob m) { return DOWN.containsKey(m); }

    // ------------------------------------------------------------------------------------------ the trigger
    /** A body hit (not the head) on a zombie. Called from HeadHealth. */
    public static void onBodyHit(Mob mob, LivingHurtEvent event, float amount) {
        if (!ZombieAIConfig.FAKE_DEATH_ENABLED.get() || DOWN.containsKey(mob) || mob.getPersistentData().getBoolean("zombieai_rising")) return;
        if (!(mob.level() instanceof ServerLevel level) || !BodyHeal.available() || !CorpseInfo.fakeAvailable()) return;
        CompoundTag d = mob.getPersistentData();
        float total = d.getFloat(K_DMG) + amount;
        d.putFloat(K_DMG, total);
        if (total < ZombieAIConfig.FAKE_DEATH_DAMAGE.get()) return;
        if (mob.getRandom().nextDouble() >= ZombieAIConfig.FAKE_DEATH_CHANCE.get()) return;
        d.putFloat(K_DMG, 0.0F);
        // pushed away from whoever hit it, harder for harder hits
        Entity from = event.getSource().getEntity();
        double dx = from != null ? mob.getX() - from.getX() : mob.getRandom().nextGaussian();
        double dz = from != null ? mob.getZ() - from.getZ() : mob.getRandom().nextGaussian();
        double len = Math.max(1.0E-4, Math.hypot(dx, dz));
        double speed = 0.08 + 0.30 * Math.min(1.0, amount / 14.0);
        final Vec3 vel = new Vec3(dx / len * speed, 0.06, dz / len * speed);
        final double spin = (mob.getRandom().nextDouble() - 0.5) * 0.4;
        level.getServer().execute(() -> begin(mob, vel, spin));
    }

    // ------------------------------------------------------------------------------------------ down
    /** The zombie falls as a ragdoll (the same entity). */
    public static boolean begin(Mob mob, Vec3 velocity, double spin) {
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
            st.ref = CorpseInfo.poseOf(rag);
            st.scale = (float) BodyBox.scaleOf(mob);
            ZombieAIMod.LOGGER.info("[fakedeath] standing pose of the ragdoll (offsets from its centre): {}", describe(st.ref, c1));
            st.rag = rag;
            st.yaw = yaw;
            long now = level.getGameTime();
            int min = ZombieAIConfig.FAKE_DEATH_MIN_SECONDS.get(), max = Math.max(min, ZombieAIConfig.FAKE_DEATH_MAX_SECONDS.get());
            st.start = now;
            st.wakeAt = now + 20L * (min + mob.getRandom().nextInt(max - min + 1));
            st.maxAt = now + 20L * max + 100L;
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
        com.example.zombieai.ai.UndreadEvents.startRise(mob, variant, roll, limbs, hip, yaw, mask);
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
        if (e.getEntity() instanceof Mob mob && DOWN.containsKey(mob)) release(mob, false);   // killed (a head kill is permanent)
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
