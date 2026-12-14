package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * "Undread" zombies (1 in 10, or made by /zombieai test undread): body damage adds up, and when it reaches their
 * health they DIE without the head being hurt (PixelGore makes the corpse / ragdoll). The corpse keeps healing, and
 * after undreadReviveSeconds the zombie gets up again at that spot. A kill through the head is permanent.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class UndreadEvents {
    private UndreadEvents() {}

    public static final String K_UNDREAD = "zombieai_undread";
    private static final String K_DMG = "zombieai_bdmg";
    private static final String K_FAKE = "zombieai_fake";
    private static final String K_HEAD = "zombieai_headhit";

    /** A hit on the head (or damage with no place on the body): if it kills, the death is permanent. */
    public static void noteHeadHit(Mob mob) {
        mob.getPersistentData().putLong(K_HEAD, mob.level().getGameTime());
    }

    static final String K_TESTDBG = "zombieai_testdbg";

    /** Log line for every judged hit on an undread zombie (and a chat line when hitDebug is on or for the test zombie). */
    public static void trace(Mob mob, net.minecraftforge.event.entity.living.LivingHurtEvent ev, HitReaction.Hit hit, boolean head, float amount) {
        if (!(mob.level() instanceof ServerLevel level) || !isUndread(mob)) return;
        net.minecraft.world.damagesource.DamageSource ds = ev.getSource();
        String zone = hit == null ? "NO PLACE" : String.format(java.util.Locale.ROOT, "h=%.2f", hit.h());
        debug(level, mob, "hit type=" + ds.getMsgId() + " direct=" + (ds.getDirectEntity() == null ? "none" : ds.getDirectEntity().getClass().getSimpleName())
                + " zone=" + zone + " -> " + (head ? "HEAD" : "BODY") + " dmg=" + amount
                + " bodyTotal=" + mob.getPersistentData().getFloat(K_DMG) + "/" + mob.getMaxHealth() + " hp=" + mob.getHealth());
    }

    private static void debug(ServerLevel level, Mob mob, String msg) {
        debug(level, mob.getX(), mob.getY(), mob.getZ(), msg, mob.getPersistentData().getBoolean(K_TESTDBG));
    }

    private static void debug(ServerLevel level, double x, double y, double z, String msg) {
        debug(level, x, y, z, msg, false);
    }

    private static void debug(ServerLevel level, double x, double y, double z, String msg, boolean force) {
        ZombieAIMod.LOGGER.info("[undread] {}", msg);
        if (!force && !ZombieAIConfig.HIT_DEBUG.get()) return;
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) < 64.0 * 64.0) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[undread] " + msg));
        }
    }

    public static boolean isUndread(Mob m) {
        return m.getPersistentData().getBoolean(K_UNDREAD) || ZombieScale.unitFor(m, 3) < ZombieAIConfig.UNDREAD_CHANCE.get();
    }

    /** Body hit on an undread zombie. @return true when handled (damage already set). */
    public static boolean bodyHit(Mob mob, LivingHurtEvent event, float amount) {
        if (!isUndread(mob) || !BodyHeal.available()) return false;
        CompoundTag d = mob.getPersistentData();
        float total = d.getFloat(K_DMG) + amount;
        d.putFloat(K_DMG, total);
        if (total >= mob.getMaxHealth() && !d.getBoolean(K_FAKE)) {
            d.putBoolean(K_FAKE, true);
            event.setAmount(100000.0F);   // the body gave out: it really dies, PixelGore makes the corpse
        } else {
            event.setAmount(0.0F);
            mob.invulnerableTime = 0;
        }
        return true;
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent e) {
        if (e.getEntity().getPersistentData().getBoolean(K_FAKE)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onXp(LivingExperienceDropEvent e) {
        if (e.getEntity().getPersistentData().getBoolean(K_FAKE)) e.setDroppedExperience(0);
    }

    /**
     * Runs FIRST and also for cancelled deaths: PixelGore may cancel the death event itself when it swaps the mob for
     * a corpse, and a handler running after it (or one that skips cancelled events) would never see the death.
     * Every death of an undread zombie that was not caused by a head hit is a "fake" death: the zombie is stored here
     * and comes back after healing.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if (!isUndread(mob)) return;
        if (!BodyHeal.available()) {
            ZombieAIMod.LOGGER.info("[undread] an undread zombie died but the PixelGore link is off: {}", BodyHeal.statusText());
            return;
        }
        CompoundTag pd = mob.getPersistentData();
        long now = level.getGameTime();
        boolean headKill = pd.contains(K_HEAD) && now - pd.getLong(K_HEAD) <= 5L;
        if (!pd.getBoolean(K_FAKE)) {
            if (headKill) {
                debug(level, mob, "died from a head hit: permanent (last head hit " + (now - pd.getLong(K_HEAD)) + " ticks ago)");
                return;
            }
            pd.putBoolean(K_FAKE, true);   // also makes the drops / xp handlers below cancel their output
        }
        String id = mob.getUUID().toString();
        for (CompoundTag old : Data.get(level).list) if (id.equals(old.getString("u"))) return;   // already stored
        CompoundTag t = new CompoundTag();
        mob.saveWithoutId(t);
        t.putString("id", EntityType.getKey(mob.getType()).toString());
        for (String k : new String[]{"DeathTime", "HurtTime", "Fire", "Motion", "ActiveEffects", "ForgeCaps"}) t.remove(k);   // fresh capabilities: the body is loaded from the corpse
        t.putFloat("Health", mob.getMaxHealth());
        CompoundTag fd = t.getCompound("ForgeData");
        fd.remove(K_DMG);
        fd.remove(K_FAKE);
        fd.remove(K_HEAD);
        fd.putBoolean(K_UNDREAD, true);
        t.put("ForgeData", fd);
        CompoundTag entry = new CompoundTag();
        entry.put("z", t);
        entry.putString("u", id);
        entry.putDouble("x", mob.getX());
        entry.putDouble("y", mob.getY());
        entry.putDouble("zz", mob.getZ());
        entry.putLong("wake", now + ZombieAIConfig.UNDREAD_HEAL_MIN_SECONDS.get() * 20L);
        entry.putLong("maxwake", now + ZombieAIConfig.UNDREAD_MAX_DOWN_SECONDS.get() * 20L);
        entry.putInt("full", fd.getInt(BodyHeal.K_FULL));
        entry.putInt("low", -1);
        Data.get(level).add(entry);
        debug(level, mob, "zombie fell, it heals for " + ZombieAIConfig.UNDREAD_HEAL_MIN_SECONDS.get() + "-" + ZombieAIConfig.UNDREAD_HEAL_MAX_SECONDS.get() + " s before it can get up");
    }

    // ------------------------------------------------------------------ the dead heal and get up
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        boolean slow = level.getGameTime() % 10 == 0;   // healing every 10 ticks, the get-up animation every tick
        tickRising(level);
        if (!slow) return;
        Data data = Data.get(level);
        if (data.list.isEmpty() || !BodyHeal.available()) return;
        for (CompoundTag en : new ArrayList<>(data.list)) {
            try {
                step(level, data, en, slow);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                // never lose the zombie: skip healing / animation from now on and just let it get up at the wake time
                ZombieAIMod.LOGGER.warn("Undread step failed, falling back to a plain wake-up", ex);
                en.putBoolean("fb", true);
                data.setDirty();
            }
        }
    }

    /** A zombie that is getting up: frozen, and (for the crawling get-ups) moved along by the server. */
    private static final class RiseState {
        long sent = -1;            // game time the clients were told to start (-1: not yet)
        int variant;
        float roll;                // how far the body lay turned onto its side
        float[] limbs;             // where the limbs were when it fell (procedural get-up), or null
        int total = -1, seed;      // length / seed of a procedural get-up (their length is worked out, not a constant)
        double ox, oy, oz;
        float yaw;
        float moved;
    }

    private static int totalOf(RiseState st) { return st.total > 0 ? st.total : RiseMath.total(st.variant); }

    private static final java.util.Map<Mob, RiseState> RISING = new java.util.IdentityHashMap<>();
    private static final String K_RISING = "zombieai_rising";

    /** {variant, ticks into it, blocks moved} of a zombie that is getting up (also while a broken-leg pose is held), or null. */
    public static float[] riseInfo(Mob m) {
        RiseState st = RISING.get(m);
        if (st == null || st.sent < 0) return null;
        long ticks = m.level().getGameTime() - st.sent;
        int total = totalOf(st);
        if (ticks >= total) {
            if (!(RiseMath.broken(st.variant) && ticks < total + 100 && m.getPose() != net.minecraft.world.entity.Pose.SWIMMING)) return null;
            return new float[]{st.variant, total - 0.01F, st.moved};
        }
        return new float[]{st.variant, ticks, st.moved};
    }

    private static boolean frozen(Mob m) {
        RiseState st = RISING.get(m);
        if (st == null) return false;
        return st.sent < 0 || m.level().getGameTime() - st.sent < totalOf(st);
    }

    /** The zombie does not tick at all while it gets up: no walking, turning, following, no other mod's movement. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTickFreeze(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Mob m) || m.level().isClientSide() || RISING.isEmpty()) return;
        if (!frozen(m)) return;
        try {
            e.setCanceled(true);
        } catch (UnsupportedOperationException ex) {
            m.setDeltaMovement(0.0, 0.0, 0.0);
        }
    }

    /**
     * The lying body is solid: another zombie that stands inside the box of the body (as drawn) is pushed out of it, so no body
     * ends up inside another one. Zombies that are getting up themselves are not pushed (they do not move), they are pushed by
     * the others instead.
     */
    private static void keepOthersOut(ServerLevel level, Mob m) {
        net.minecraft.world.phys.AABB box = m.getBoundingBox();
        for (Mob o : level.getEntitiesOfClass(Mob.class, box.inflate(0.05), e -> e != m && e.isAlive() && ZombieScale.applies(e) && !RISING.containsKey(e))) {
            net.minecraft.world.phys.AABB ob = o.getBoundingBox();
            double ox = Math.min(box.maxX - ob.minX, ob.maxX - box.minX), oz = Math.min(box.maxZ - ob.minZ, ob.maxZ - box.minZ);
            if (ox <= 0.0 || oz <= 0.0) continue;
            double push = 0.10;
            net.minecraft.world.phys.Vec3 c = box.getCenter(), oc = ob.getCenter();
            if (ox < oz) o.push(Math.signum(oc.x - c.x) * push, 0.0, 0.0);
            else o.push(0.0, 0.0, Math.signum(oc.z - c.z) * push);
        }
    }

    private static void tickRising(ServerLevel level) {
        if (RISING.isEmpty()) return;
        long now = level.getGameTime();
        RISING.entrySet().removeIf(en -> {
            Mob m = en.getKey();
            RiseState st = en.getValue();
            if (m.level() != level) return false;
            if (!m.isAlive()) { endRise(m); return true; }
            m.getNavigation().stop();
            m.setTarget(null);
            if (st.sent < 0) { m.setDeltaMovement(0.0, 0.0, 0.0); return false; }
            long ticks = now - st.sent;
            int total = totalOf(st);
            if (ticks < total) {
                m.setDeltaMovement(0.0, 0.0, 0.0);
                m.setYRot(st.yaw);
                m.yRotO = st.yaw;
                m.yBodyRot = st.yaw;
                m.yBodyRotO = st.yaw;
                m.setYHeadRot(st.yaw);
                m.yHeadRotO = st.yaw;
                float d = RiseMath.dist(st.variant, ticks);   // the crawling get-ups really move forward
                if (d > st.moved) {
                    BodyBox.resetBox(m);   // move() re-centres the position on the box: it must be the ordinary one for that
                    double rad = Math.toRadians(st.yaw);
                    m.move(net.minecraft.world.entity.MoverType.SELF,
                            new net.minecraft.world.phys.Vec3(-Math.sin(rad) * (d - st.moved), 0.0, Math.cos(rad) * (d - st.moved)));
                    st.moved = d;
                }
                BodyBox.apply(m, st.variant, ticks, st.moved, st.roll, st.seed, st.limbs);   // the hitbox is the body as it is drawn
                if ((ticks & 1L) == 0L) keepOthersOut(level, m);
                return false;
            }
            // done. Broken legs: the zombie is held (not frozen) until the crawl of the other mod has started
            if (RiseMath.broken(st.variant) && ticks < total + 100 && m.getPose() != net.minecraft.world.entity.Pose.SWIMMING) {
                BodyBox.apply(m, st.variant, total - 0.01F, st.moved, st.roll, st.seed, st.limbs);
                return false;
            }
            endRise(m);
            return true;
        });
    }

    /**
     * Starts a get-up on a zombie that is alive and lying / crawling where it is (a crawler whose legs have healed): the same
     * freeze, hitbox and client animation a revived Undread zombie gets, without replacing the entity.
     * @return false when it is already rising
     */
    public static boolean startLiveRise(Mob mob, int variant) {
        if (!(mob.level() instanceof ServerLevel level) || RISING.containsKey(mob)) return false;
        if (variant == RiseMath.STOMACH) variant = RiseMath.PROC_FRONT;   // a crawler lies on its stomach
        final int seed = level.getRandom().nextInt();
        final int total = RiseMath.isProcedural(variant) ? ProcPose.plan(variant == RiseMath.PROC_FRONT, 0.0F, seed, null, false).total() : RiseMath.total(variant);
        RiseState st = new RiseState();
        st.variant = variant;
        st.total = total;
        st.seed = seed;
        st.ox = mob.getX(); st.oy = mob.getY(); st.oz = mob.getZ();
        st.yaw = mob.yBodyRot;
        st.sent = level.getGameTime();
        RISING.put(mob, st);
        mob.setNoAi(true);
        mob.getPersistentData().putBoolean(K_RISING, true);
        mob.getNavigation().stop();
        com.example.zombieai.net.ZombieNet.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new com.example.zombieai.net.RisePacket(mob.getId(), total, variant, 0.0F, seed, null, true));   // from its live crawl pose
        return true;
    }

    /**
     * A fake-dead zombie (its own PixelGore ragdoll, see FakeDeath) gets up: the SAME entity is put where its hips lie, turned the way
     * its body lies, and the procedural get-up starts from the limb angles the ragdoll had in its last tick.
     */
    public static boolean startRise(Mob mob, int variant, float roll, float[] limbs, net.minecraft.world.phys.Vec3 hip, float yaw, int packed) {
        if (!(mob.level() instanceof ServerLevel level) || RISING.containsKey(mob)) return false;
        // the seed carries what the get-up has to know: bits 28-31 which limbs are broken (arms 0,1, legs 2,3), bits 23-27 how it was hit
        final int seed = (level.getRandom().nextInt() & 0x007FFFFF) | ((packed & 15) << 28) | (((packed >> 4) & 31) << 23);
        final float[] fl = ProcPose.quantize(limbs);
        final float fr = Math.round(Math.max(-254.0F, Math.min(254.0F, roll)) / 2.0F) * 2.0F;
        double x = mob.getX(), y = mob.getY(), z = mob.getZ();
        mob.moveTo(x, y, z, yaw, 0.0F);
        mob.yBodyRot = yaw; mob.yBodyRotO = yaw; mob.setYHeadRot(yaw); mob.yHeadRotO = yaw; mob.yRotO = yaw;
        if (hip != null) {
            RisePose.Out f0 = RisePose.pose(variant, 0.0F, fr, seed, fl);
            double sg = BodyBox.scaleOf(mob), rad = Math.toRadians(yaw);
            double rx = -Math.cos(rad), rz = -Math.sin(rad), fx = -Math.sin(rad), fz = Math.cos(rad);
            double px = RisePose.rollX(0.0F, f0.hipY, f0.roll), pz = f0.hipZ;
            double nx = hip.x - sg * (px * rx - pz * fx), nz = hip.z - sg * (px * rz - pz * fz);
            if (Math.hypot(nx - x, nz - z) < 3.0) { x = nx; z = nz; }
            y = groundYAt(level, hip.x, hip.y, hip.z);
            mob.moveTo(x, y, z, yaw, 0.0F);
        }
        final int total = ProcPose.plan(RisePose.front(variant), fr, seed, fl, RisePose.crippled(variant)).total();
        RiseState st = new RiseState();
        st.variant = variant;
        st.total = total;
        st.seed = seed;
        st.roll = fr;
        st.limbs = fl;
        st.ox = x; st.oy = y; st.oz = z;
        st.yaw = yaw;
        st.sent = level.getGameTime();
        RISING.put(mob, st);
        mob.setNoAi(true);
        mob.getPersistentData().putBoolean(K_RISING, true);
        mob.getNavigation().stop();
        com.example.zombieai.net.ZombieNet.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new com.example.zombieai.net.RisePacket(mob.getId(), total, variant, fr, seed, fl, false, x, y, z, yaw));   // the exact place and yaw: drawn there from the first frame
        return true;
    }

    private static void endRise(Mob m) {
        BodyBox.clear(m);
        m.setNoAi(false);
        m.setInvulnerable(false);
        m.setInvisible(false);
        m.getPersistentData().remove(K_RISING);
    }

    /** A rising zombie that was saved mid-animation (server stopped) must not stay frozen. */
    @SubscribeEvent
    public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Mob m)) return;
        if (m.getPersistentData().getBoolean(K_RISING) && !RISING.containsKey(m)) endRise(m);
    }

    private static void step(ServerLevel level, Data data, CompoundTag en, boolean slow) throws ReflectiveOperationException {
        boolean rising = false;
        if (!rising && !slow) return;
        double x = en.getDouble("x"), y = en.getDouble("y"), z = en.getDouble("zz");
        if (!level.isLoaded(net.minecraft.core.BlockPos.containing(x, y, z))) return;   // waits until the area loads
        boolean fallback = en.getBoolean("fb");
        if (!rising && en.contains("u")) {   // the original: still alive = the death was cancelled by someone else
            Entity orig = level.getEntity(java.util.UUID.fromString(en.getString("u")));
            if (orig instanceof Mob om && om.isAlive()) {
                om.getPersistentData().remove(K_FAKE);
                data.list.remove(en);
                data.setDirty();
                debug(level, x, y, z, "the zombie did not die after all, revival dropped");
                return;
            }
        }
        Entity corpse = null;
        if (en.contains("cu")) {   // the corpse found earlier, by its own id: it can be anywhere, it may even have drifted
            Entity byId = level.getEntity(java.util.UUID.fromString(en.getString("cu")));
            if (byId != null && BodyHeal.corpseClass.isInstance(byId) && !byId.isRemoved()) corpse = byId;
        }
        double best = Double.MAX_VALUE;
        if (corpse == null && !rising) {
            for (Entity c : level.getEntities((Entity) null, new AABB(x - 6, y - 4, z - 6, x + 6, y + 4, z + 6),
                    c -> BodyHeal.corpseClass.isInstance(c))) {
                double dd = c.distanceToSqr(x, y, z);
                if (dd < best) { best = dd; corpse = c; }
            }
            if (corpse != null) en.putString("cu", corpse.getUUID().toString());
        }
        CompoundTag bodyTag = null;
        boolean ready = rising;   // gets up once the body is healed to its cap (after the minimum time down)
        if (corpse != null && !fallback) {
            if (!rising) {
                en.putDouble("x", corpse.getX());
                en.putDouble("y", corpse.getY());
                en.putDouble("zz", corpse.getZ());
            }
            Object body = BodyHeal.corpseBody(corpse);
            BodyHeal.keepAlive(corpse, en);   // the corpse of a zombie that will get up must not despawn
            if (body != null) {
                // The head is shot (or bitten, hit, blown) while the zombie lies down: PixelGore carves voxels out of the head,
                // so a drop of the head's voxel count = the zombie dies for good, in the ragdoll state.
                int hn = BodyHeal.headCount(body);
                int hprev = en.contains("hh") ? en.getInt("hh") : hn;
                if (hn >= 0 && hn < hprev - 1) {
                    debug(level, x, y, z, "its head was hit while it lay there (" + hprev + " -> " + hn + " voxels): it dies for good");
                    data.list.remove(en);
                    data.setDirty();
                    return;   // no more keep-alive: the corpse despawns like any other
                }
                if (hn >= 0 && rising) en.putInt("hh", hn);
            }
            if (body != null && !rising) {
                int cur = BodyHeal.count(body);
                int full = Math.max(en.getInt("full"), cur);
                int low = en.getInt("low") < 0 ? cur : Math.min(en.getInt("low"), cur);
                en.putInt("full", full);
                en.putInt("low", low);
                long now = level.getGameTime();
                if (!en.contains("rate")) {   // first look at the corpse: how long the healing takes follows from how much is missing
                    double lost = full > 0 ? (double) (full - low) / full : 0.0;
                    int mn = ZombieAIConfig.UNDREAD_HEAL_MIN_SECONDS.get();
                    int mx = Math.max(mn, ZombieAIConfig.UNDREAD_HEAL_MAX_SECONDS.get());
                    double secs = mn + (mx - mn) * Math.max(0.0, Math.min(1.0, lost / 0.5));
                    int deficit = Math.max(1, BodyHeal.ceiling(full, low) - cur);
                    en.putBoolean("lbk", BodyHeal.legsBroken(body, en.getCompound("z").getCompound("ForgeData")));   // broken legs: how it fell
                    en.putInt("rate", Math.max(1, (int) Math.ceil(deficit / (secs * 2.0))));   // voxels per 10-tick step
                    en.putLong("wake", now + (long) (secs * 20.0));
                    debug(level, x, y, z, String.format(java.util.Locale.ROOT, "body %d/%d voxels (%.0f%% lost): heals %d voxels to the cap in %.0f s",
                            cur, full, lost * 100.0, deficit, secs));
                }
                if (BodyHeal.healLimited(body, en.getInt("rate"), full, low) > 0) BodyHeal.syncCorpse(corpse);
                int hh2 = BodyHeal.headCount(body);
                if (hh2 >= 0) en.putInt("hh", hh2);   // after the healing: only damage can make it drop below this
                bodyTag = BodyHeal.saveBody(body);
                int after = BodyHeal.count(body);
                int tolerance = Math.max(2, (full - low) / 100);
                int cap = BodyHeal.ceiling(full, low);
                boolean healed = after >= cap - tolerance;   // healed to the cap
                // Getting up depends on the healing only. The one exception: a body that stopped growing for 30 s (nothing
                // left that can grow back) would keep the zombie down forever, so that counts as healed as far as it can be.
                if (after != en.getInt("lc") || !en.contains("lt")) {
                    en.putInt("lc", after);
                    en.putLong("lt", now);
                }
                boolean stalled = !healed && now - en.getLong("lt") >= 30L * 20L;
                ready = (healed && now >= en.getLong("wake")) || stalled;
                if (ready) debug(level, x, y, z, "body healed " + after + "/" + cap + " voxels (cap of " + full + ")" + (stalled ? ", it stopped growing" : ""));
            }
        }
        data.setDirty();
        if (fallback || corpse == null || BodyHeal.corpseBody(corpse) == null) ready = ready || level.getGameTime() >= en.getLong("wake");
        if (!ready) return;

        // ---- the zombie gets up: the corpse is replaced by a real zombie that lies down and rises (client-side animation)
        float yaw = 0.0F;
        int variant = en.getBoolean("lbk") ? RiseMath.BROKEN_BACK : RiseMath.NORMAL;
        float startRoll = 0.0F;
        float[] startLimbs = null;
        net.minecraft.world.phys.Vec3 startHip = null;
        if (corpse != null) {
            double gy = groundY(level, corpse);
            yaw = CorpseInfo.restYaw(corpse, corpse.getYRot());
            CorpseInfo.Lying lay = fallback ? null : CorpseInfo.measure(corpse, BodyHeal.corpseBody(corpse), gy, yaw, en.getBoolean("lbk"));
            debug(level, x, y, z, "GET-UP START: pose read = " + (lay == null ? "NO (measure failed)" : lay.limbs == null ? "NO limbs (tidy start!)" : "yes, limbs "
                    + java.util.Arrays.toString(java.util.Arrays.stream(new float[][]{lay.limbs}).findFirst().get()))
                    + ", hips " + (lay == null || lay.hip == null ? "unknown (corpse position used)" : "known")
                    + ", face " + (lay != null && lay.down ? "down" : "up") + ", roll " + (lay == null ? "?" : String.valueOf(Math.round(lay.roll))), true);
            if (lay != null && lay.hip != null) {
                startHip = lay.hip;                                          // the zombie is put where the ragdoll's hips are
                gy = groundYAt(level, lay.hip.x, lay.hip.y, lay.hip.z);      // and on the floor under them
            }
            boolean down = lay != null && lay.down;
            startRoll = lay != null ? lay.roll : 0.0F;   // lying on its side: it starts turned and rolls flat while it gets up
            if (lay != null) {
                startLimbs = lay.limbs;                  // every limb as the ragdoll left it: the zombie sorts them out first
                yaw = lay.yaw;                           // turned the way its body points
            }
            variant = RiseMath.variant(en.getBoolean("lbk"), down);
            debug(level, x, y, z, "get-up variation " + (variant + 1) + (en.getBoolean("lbk") ? " (broken legs)" : "") + (down ? " (on its stomach)" : ""));
            // the zombie stands where the corpse is; the client draws it lying with its hips on that very spot
            en.putDouble("x", corpse.getX());
            en.putDouble("zz", corpse.getZ());
            en.putDouble("y", gy);
            if (bodyTag == null && !fallback && BodyHeal.corpseBody(corpse) != null) bodyTag = BodyHeal.saveBody(BodyHeal.corpseBody(corpse));
        }

        // A body that gets up without broken legs works out how (ProcPose) from the way it lies, unless that is switched off.
        if (variant == RiseMath.NORMAL || variant == RiseMath.STOMACH) {
            variant = variant == RiseMath.STOMACH ? RiseMath.PROC_FRONT : RiseMath.PROC_BACK;
        } else if (RiseMath.broken(variant)) {
            variant = RiseMath.PROC_BROKEN;   // broken legs: no prepared animation either, the body is dragged up on its arms from the way it lies
        }

        // ---- wake up, in separate steps so a problem can be traced to the step that causes it:
        //      1. the corpse is removed  2. ten ticks later the zombie is added  3. ten ticks later it gets its healed body
        debug(level, x, y, z, "waking the zombie now");
        data.list.remove(en);
        data.setDirty();
        final CompoundTag zt = en.getCompound("z").copy();
        final double fx = en.getDouble("x"), fy = en.getDouble("y"), fz = en.getDouble("zz");
        final float fyaw = yaw;
        final int fvar = variant;
        final float froll = Math.round(Math.max(-254.0F, Math.min(254.0F, startRoll)) / 2.0F) * 2.0F;   // as it travels in the packet
        final int fseed = level.getRandom().nextInt();
        final float[] flimbs = ProcPose.quantize(startLimbs);
        final CompoundTag fbody = bodyTag == null ? null : bodyTag.copy();
        final int ffull = en.getInt("full"), flow = en.getInt("low");
        // The corpse stays (as the ragdoll lay, motionless) until the clients have been told to draw the zombie; it is removed in
        // the very tick the zombie becomes visible, so there is no empty moment and no moment with two bodies in between.
        final net.minecraft.server.MinecraftServer srv = level.getServer();
        final Entity fcorpse = corpse;
        final net.minecraft.world.phys.Vec3 fhip = startHip;
        spawnRevived(level, srv, zt, fx, fy, fz, fyaw, fbody, ffull, flow, fvar, froll, fseed, flimbs, fhip, fcorpse);
    }

    /**
     * /zombieai test getup1..4: a zombie that does one of the four get-ups at once (0 normal, 1 stomach, 2 broken legs on
     * the back, 3 broken legs on the stomach). Through the very same code a real Undread zombie rises with.
     */
    public static boolean testGetUp(ServerLevel level, Mob zombie, float yaw, int variant) {
        return testGetUp(level, zombie, yaw, variant, 0.0F);
    }

    /** The same with a body that lies turned onto its side by roll degrees (the procedural get-ups, variants 8 / 9, use it). */
    public static boolean testGetUp(ServerLevel level, Mob zombie, float yaw, int variant, float roll) {
        return testGetUp(level, zombie, yaw, variant, roll, null);
    }

    /** The same with the limbs in the given positions (see CorpseInfo.Lying.limbs), as a ragdoll can leave them. */
    public static boolean testGetUp(ServerLevel level, Mob zombie, float yaw, int variant, float roll, float[] limbs) {
        CompoundTag zt = new CompoundTag();
        if (!zombie.save(zt)) return false;
        spawnRevived(level, level.getServer(), zt, zombie.getX(), zombie.getY(), zombie.getZ(), yaw, null, 0, -1, variant,
                Math.round(Math.max(-254.0F, Math.min(254.0F, roll)) / 2.0F) * 2, level.getRandom().nextInt(), ProcPose.quantize(limbs), null, null);
        return true;
    }

    private static void spawnRevived(ServerLevel level, net.minecraft.server.MinecraftServer srv, CompoundTag zt, double x, double y, double z,
                                     float yaw, CompoundTag bodyTag, int full, int low, int variant, float startRoll, int seed, float[] limbs,
                                     net.minecraft.world.phys.Vec3 hip, Entity corpse) {
        Entity ent = EntityType.create(zt, level).orElse(null);
        if (!(ent instanceof Mob mob)) {
            ZombieAIMod.LOGGER.warn("[undread] could not rebuild the zombie from its saved data");
            return;
        }
        Entity same = level.getEntity(mob.getUUID());   // the dead original, if it is somehow still there
        if (same != null) {
            ZombieAIMod.LOGGER.info("[undread] removing the dead original ({})", same.getClass().getSimpleName());
            same.discard();
        }
        mob.moveTo(x, y, z, yaw != 0.0F ? yaw : mob.getYRot(), 0.0F);
        mob.setYHeadRot(mob.getYRot());
        mob.yBodyRot = mob.getYRot();
        if (hip != null) {
            // frame 0 of the get-up is the ragdoll as it lay: put the zombie so that its hips are exactly where the ragdoll's hips are
            RisePose.Out f0 = RisePose.pose(variant, 0.0F, startRoll, seed, limbs);
            double sg = BodyBox.scaleOf(mob), rad = Math.toRadians(mob.getYRot());
            double rx = -Math.cos(rad), rz = -Math.sin(rad), fx = -Math.sin(rad), fz = Math.cos(rad);
            double px = RisePose.rollX(0.0F, f0.hipY, f0.roll), pz = f0.hipZ;
            double nx = hip.x - sg * (px * rx - pz * fx), nz = hip.z - sg * (px * rz - pz * fz);
            if (Math.hypot(nx - x, nz - z) < 3.0) mob.moveTo(nx, y, nz, mob.getYRot(), 0.0F);
            else ZombieAIMod.LOGGER.warn("[undread] hips {} blocks from the corpse: position not corrected", String.format("%.1f", Math.hypot(nx - x, nz - z)));
        }
        mob.setHealth(mob.getMaxHealth());
        CompoundTag fd = mob.getPersistentData();
        if (low >= 0) {
            fd.putInt(BodyHeal.K_FULL, full);
            fd.putInt(BodyHeal.K_LOW, low);
        }
        mob.setNoAi(true);
        // (no setInvulnerable: BodyBoxEvents lets only hits on the animated head through while it gets up)
        mob.setInvisible(true);   // until the clients are told to draw the get-up pose
        mob.getPersistentData().putBoolean(K_RISING, true);
        boolean added = level.addFreshEntity(mob);
        if (added) {
            RiseState st = new RiseState();
            st.variant = variant;
            st.seed = seed;
            st.total = RiseMath.isProcedural(variant) ? ProcPose.plan(RisePose.front(variant), startRoll, seed, limbs, RisePose.crippled(variant)).total() : RiseMath.total(variant);
            st.limbs = limbs;
            st.roll = startRoll;
            st.ox = x; st.oy = y; st.oz = z;
            st.yaw = mob.getYRot();
            RISING.put(mob, st);
            final Mob rm = mob;
            srv.tell(new net.minecraft.server.TickTask(srv.getTickCount() + 3, () -> {
                if (!rm.isAlive()) return;
                com.example.zombieai.net.ZombieNet.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> rm),
                        new com.example.zombieai.net.RisePacket(rm.getId(), st.total, variant, startRoll, seed, limbs));
                rm.setInvisible(false);
                if (corpse != null) corpse.discard();   // the swap: the zombie is drawn in the pose the corpse had, in this very tick
                st.sent = level.getGameTime();
            }));
        }
        debug(level, x, y, z, added ? "step 2/3: the zombie got up" : "step 2/3: the zombie could NOT be added (duplicate UUID?)");
        if (bodyTag != null && added) {
            final Mob fm = mob;
            srv.tell(new net.minecraft.server.TickTask(srv.getTickCount() + 10, () -> {
                try {
                    if (!fm.isAlive()) return;
                    Object nb = BodyHeal.bodyOf(fm);
                    if (nb == null) return;
                    BodyHeal.loadBody(nb, bodyTag);
                    BodyHeal.syncMob(fm, nb);
                    ZombieAIMod.LOGGER.info("[undread] step 3/3: healed body loaded and synced");
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    ZombieAIMod.LOGGER.warn("[undread] body load after get-up failed", ex);
                }
            }));
        }
    }

    /** Top of the floor under the corpse. */
    private static double groundY(ServerLevel level, Entity corpse) {
        return groundYAt(level, corpse.getX(), corpse.getY(), corpse.getZ());
    }

    /** Top of the floor under a point of the lying body. */
    static double groundYAt(ServerLevel level, double x, double y, double z) {
        net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(x, y, z);
        for (int i = 0; i < 4; i++) {
            net.minecraft.core.BlockPos b = p.below(i);
            net.minecraft.world.phys.shapes.VoxelShape s = level.getBlockState(b).getCollisionShape(level, b);
            if (s.isEmpty()) continue;
            double top = b.getY() + s.max(net.minecraft.core.Direction.Axis.Y);
            if (top > y + 0.35) continue;   // a surface above the body is not the ground it lies on
            return top;
        }
        return y - 0.3;
    }

    /** The zombies that are lying dead and will get up, per dimension (saved with the world). */
    public static final class Data extends SavedData {
        final List<CompoundTag> list = new ArrayList<>();

        static Data get(ServerLevel l) {
            return l.getDataStorage().computeIfAbsent(Data::load, Data::new, "zombieai_undread");
        }

        static Data load(CompoundTag t) {
            Data d = new Data();
            for (Tag x : t.getList("e", Tag.TAG_COMPOUND)) d.list.add((CompoundTag) x);
            return d;
        }

        void add(CompoundTag e) { list.add(e); setDirty(); }

        @Override
        public CompoundTag save(CompoundTag t) {
            ListTag l = new ListTag();
            l.addAll(list);
            t.put("e", l);
            return t;
        }
    }
}
