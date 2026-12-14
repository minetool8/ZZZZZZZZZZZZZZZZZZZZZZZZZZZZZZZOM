package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

/**
 * PixelGore compat (reflection only, the mod runs without it): zombie bodies slowly grow back, but only up to
 * {@code bodyHealMaxFraction} (80%) of the damage they took: ceiling = lowest voxel count + 0.8 * (full - lowest).
 * PixelGore itself only regenerates players.
 */
public final class BodyHeal {
    private BodyHeal() {}

    /** Detected by its classes, not by a guessed mod id (the id of the jar is not known to be "pixelgore"). */
    public static final boolean PIXELGORE = detect();
    private static String failReason = "";

    private static boolean detect() {
        try {
            Class.forName("com.pixelg.gore.body.BodyState", false, BodyHeal.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return ModList.get().isLoaded("pixelgore");
        }
    }

    /** One line for the test command: is the PixelGore link working? */
    public static String statusText() {
        if (!PIXELGORE) return "PixelGore NOT found (classes com.pixelg.gore.* missing)";
        if (!init()) return "PixelGore found but its API did not match: " + failReason;
        return "PixelGore API OK";
    }
    public static final String K_FULL = "zombieai_vfull";
    public static final String K_LOW = "zombieai_vlow";
    private static final Random RANDOM = new Random();

    private static boolean failed;
    private static boolean ready;
    private static Method get, regenerate, grid, count, save, load, syncMob, syncCorpse;
    private static Field lastDamage, corpseBody;
    private static Object[] parts;
    public static Class<?> corpseClass;

    private static boolean init() {
        if (failed) return false;
        if (ready) return true;
        try {
            Class<?> cap = Class.forName("com.pixelg.gore.body.BodyCapability");
            Class<?> state = Class.forName("com.pixelg.gore.body.BodyState");
            Class<?> part = Class.forName("com.pixelg.gore.body.BodyPart");
            Class<?> net = Class.forName("com.pixelg.gore.network.GoreNetwork");
            corpseClass = Class.forName("com.pixelg.gore.entity.CorpseEntity");
            get = cap.getMethod("get", Entity.class);
            regenerate = state.getMethod("regenerate", int.class, Random.class);
            grid = state.getMethod("grid", part);
            count = Class.forName("com.pixelg.gore.body.VoxelGrid").getMethod("count");
            save = state.getMethod("save");
            load = state.getMethod("load", CompoundTag.class);
            lastDamage = state.getField("lastDamageTime");
            parts = part.getEnumConstants();
            syncMob = net.getMethod("syncToTrackers", net.minecraft.world.entity.LivingEntity.class, state);
            syncCorpse = net.getMethod("syncCorpseToTrackers", corpseClass);
            corpseBody = corpseClass.getDeclaredField("body");
            corpseBody.setAccessible(true);
            ready = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            failed = true;
            failReason = e.toString();
            ZombieAIMod.LOGGER.warn("PixelGore body healing / undread revival is off (API not found): {}", e.toString());
            return false;
        }
    }

    public static boolean available() { return PIXELGORE && init(); }

    public static Object bodyOf(Entity e) throws ReflectiveOperationException { return get.invoke(null, e); }
    public static Object corpseBody(Entity corpse) throws ReflectiveOperationException { return corpseBody.get(corpse); }
    public static CompoundTag saveBody(Object body) throws ReflectiveOperationException { return (CompoundTag) save.invoke(body); }
    public static void loadBody(Object body, CompoundTag t) throws ReflectiveOperationException { load.invoke(body, t); }
    public static void syncMob(Mob m, Object body) throws ReflectiveOperationException { syncMob.invoke(null, m, body); }
    public static void syncCorpse(Entity c) throws ReflectiveOperationException { syncCorpse.invoke(null, c); }

    public static int count(Object body) throws ReflectiveOperationException {
        int n = 0;
        for (Object p : parts) {
            Object g = grid.invoke(body, p);
            if (g != null) n += (Integer) count.invoke(g);   // a part without a grid counts as empty
        }
        return n;
    }

    /** Grows back up to {@code want} voxels, never above the 80% ceiling. @return voxels grown */
    public static int healLimited(Object body, int want, int full, int low) throws ReflectiveOperationException {
        int ceiling = ceiling(full, low);
        int n = Math.min(want, ceiling - count(body));
        return n > 0 ? (Integer) regenerate.invoke(body, n, RANDOM) : 0;
    }

    public static int ceiling(int full, int low) {
        return low + (int) (ZombieAIConfig.BODY_HEAL_MAX_FRACTION.get() * Math.max(0, full - low));
    }

    private static final String K_PMAX = "zombieai_pmax";

    /** Remembers the most voxels each body part ever had (to tell broken legs from healthy ones). */
    public static void trackParts(Object body, CompoundTag d) throws ReflectiveOperationException {
        int[] mx = d.getIntArray(K_PMAX);
        if (mx.length != parts.length) mx = new int[parts.length];
        boolean ch = false;
        for (int i = 0; i < parts.length; i++) {
            Object g = grid.invoke(body, parts[i]);
            int c = g == null ? 0 : (Integer) count.invoke(g);
            if (c > mx[i]) { mx[i] = c; ch = true; }
        }
        if (ch) d.putIntArray(K_PMAX, mx);
    }

    /** A leg with less than half of the voxels it once had counts as broken. */
    public static boolean legsBroken(Object body, CompoundTag d) throws ReflectiveOperationException {
        int[] mx = d.getIntArray(K_PMAX);
        if (mx.length != parts.length) return false;
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].toString().toUpperCase(java.util.Locale.ROOT).contains("LEG")) continue;
            Object g = grid.invoke(body, parts[i]);
            int c = g == null ? 0 : (Integer) count.invoke(g);
            if (mx[i] >= 20 && c < mx[i] * 0.5) return true;
        }
        return false;
    }

    /** Which limbs are broken: bit 0 right arm, 1 left arm, 2 right leg, 3 left leg (less than half of the voxels it once had, or gone). */
    public static int limbMask(Object body, CompoundTag d) throws ReflectiveOperationException {
        trackParts(body, d);
        int[] mx = d.getIntArray(K_PMAX);
        if (mx.length != parts.length) return 0;
        int mask = 0;
        for (int i = 0; i < parts.length; i++) {
            String n = parts[i].toString().toUpperCase(java.util.Locale.ROOT);
            int bit = n.contains("RIGHT_ARM") ? 0 : n.contains("LEFT_ARM") ? 1 : n.contains("RIGHT_LEG") ? 2 : n.contains("LEFT_LEG") ? 3 : -1;
            if (bit < 0) continue;
            Object g = grid.invoke(body, parts[i]);
            int c = g == null ? 0 : (Integer) count.invoke(g);
            if (mx[i] >= 20 && c < mx[i] * 0.5) mask |= 1 << bit;
        }
        return mask;
    }

    private static Object headPart;

    /** Voxels left in the head (-1 when unknown). A drop while the zombie lies down means the head was hit. */
    public static int headCount(Object body) throws ReflectiveOperationException {
        if (headPart == null) {
            for (Object p : parts) if (p.toString().equalsIgnoreCase("HEAD")) headPart = p;
            if (headPart == null && parts.length > 0) headPart = parts[0];
        }
        if (headPart == null) return -1;
        Object g = grid.invoke(body, headPart);
        return g == null ? -1 : (Integer) count.invoke(g);
    }

    private static Field lifeField;
    private static boolean lifeTried;

    /**
     * Keeps the corpse of a zombie that will get up from despawning: PixelGore's {@code life} counter of the corpse is put
     * back to the value it had when the zombie fell. @param en the stored entry (remembers the first value)
     */
    public static void keepAlive(Entity corpse, CompoundTag en) {
        if (!lifeTried) {
            lifeTried = true;
            try {
                lifeField = corpseClass.getDeclaredField("life");
                lifeField.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                ZombieAIMod.LOGGER.warn("[undread] corpse has no 'life' field, it may despawn while the zombie is down: {}", e.toString());
            }
        }
        if (lifeField == null) return;
        try {
            Class<?> ty = lifeField.getType();
            if (ty == int.class || ty == long.class) {
                long v = ty == int.class ? lifeField.getInt(corpse) : lifeField.getLong(corpse);
                if (!en.contains("life0")) {
                    en.putLong("life0", v);
                    ZombieAIMod.LOGGER.info("[undread] corpse life counter starts at {} ({}), it is held there while the zombie is down", v, ty);
                }
                long base = en.getLong("life0");
                if (ty == int.class) lifeField.setInt(corpse, (int) base); else lifeField.setLong(corpse, base);
            } else if (ty == float.class || ty == double.class) {
                double v = ty == float.class ? lifeField.getFloat(corpse) : lifeField.getDouble(corpse);
                if (!en.contains("life0d")) en.putDouble("life0d", v);
                double base = en.getDouble("life0d");
                if (ty == float.class) lifeField.setFloat(corpse, (float) base); else lifeField.setDouble(corpse, base);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            lifeField = null;
            ZombieAIMod.LOGGER.warn("[undread] could not hold the corpse life counter: {}", e.toString());
        }
    }

    public static int corpseVoxelsPerStep() {
        return Math.max(1, (int) Math.round(ZombieAIConfig.UNDREAD_CORPSE_HEAL_VOXELS_PER_SECOND.get() / 2.0));
    }

    public static int voxelsPerStep() {
        return Math.max(1, (int) Math.round(ZombieAIConfig.BODY_HEAL_VOXELS_PER_SECOND.get() / 2.0));
    }


    // ------------------------------------------------------------------ crawling (leg injury): hit zones and recovery
    private static boolean crawlReady, crawlFailed;
    private static Method isCrawlingM, formM, createGridM, partBoxM, gridToLong, gridFromLong, formContains, gridGet, gridSet;
    private static Field gridsF, dirtyF, revF, partW, partH, partD;
    private static final String K_CRAWL = "zombieai_crawlsince";
    private static final int CRAWL_HARD_CAP_SECONDS = 600;   // a crawler that has made no progress for this long gets its legs made whole

    /** Separate from init(): an older / newer PixelGore without these members only loses the crawl features. */
    private static boolean initCrawl() {
        if (crawlReady) return true;
        if (crawlFailed || !init()) return false;
        try {
            Class<?> state = Class.forName("com.pixelg.gore.body.BodyState");
            Class<?> part = Class.forName("com.pixelg.gore.body.BodyPart");
            Class<?> vg = Class.forName("com.pixelg.gore.body.VoxelGrid");
            isCrawlingM = state.getMethod("isCrawling");
            formM = state.getMethod("form");
            gridsF = state.getField("grids");
            dirtyF = state.getField("dirty");
            revF = state.getField("revision");
            Class<?> formC = Class.forName("com.pixelg.gore.body.BodyForm");
            createGridM = formC.getMethod("createGrid", part);
            formContains = formC.getMethod("contains", part, int.class, int.class, int.class);
            gridGet = vg.getMethod("get", int.class, int.class, int.class);
            gridSet = vg.getMethod("set", int.class, int.class, int.class);
            partW = part.getField("w");
            partH = part.getField("h");
            partD = part.getField("d");
            partBoxM = Class.forName("com.pixelg.gore.body.CrawlPose").getMethod("partBox", net.minecraft.world.entity.LivingEntity.class, part);
            gridToLong = vg.getMethod("toLongArray");
            gridFromLong = vg.getMethod("fromLongArray", long[].class);
            crawlReady = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            crawlFailed = true;
            ZombieAIMod.LOGGER.warn("PixelGore crawl features (headshots on crawlers, leg recovery) are off (API not found): {}", e.toString());
            return false;
        }
    }

    private static boolean isLeg(Object part) { return part.toString().toUpperCase(java.util.Locale.ROOT).contains("LEG"); }

    /** True while PixelGore draws this zombie crawling (an injured leg). */
    /** The box around the crawling body (the union of PixelGore's boxes of its parts), or null. A crawler's head is out of the standing-size hitbox. */
    public static net.minecraft.world.phys.AABB crawlBox(Mob mob) {
        if (!PIXELGORE || !initCrawl()) return null;
        try {
            net.minecraft.world.phys.AABB u = null;
            for (int i = 0; i < parts.length; i++) {
                net.minecraft.world.phys.AABB b = (net.minecraft.world.phys.AABB) partBoxM.invoke(null, mob, parts[i]);
                if (b != null) u = u == null ? b : u.minmax(b);
            }
            if (u == null || u.getXsize() > 3.0 || u.getZsize() > 3.0 || u.getYsize() > 2.5) return null;
            return u;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Method hitWorldToPixel, carveSphereM;

    /**
     * Carves a wound into the zombie's PixelGore body at a point of a STANDING body (the zombie's own position and yaw), radius in pixels.
     * Returns the number of voxels removed, or -1 when PixelGore cannot be driven.
     */
    public static int carveAt(Mob mob, Object body, net.minecraft.world.phys.Vec3 standingPoint, double radius) {
        if (!PIXELGORE || body == null) return -1;
        try {
            if (hitWorldToPixel == null) {
                Class<?> hc = Class.forName("com.pixelg.gore.events.HitCalc");
                hitWorldToPixel = hc.getMethod("worldToPixel", net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.phys.Vec3.class);
                carveSphereM = body.getClass().getMethod("carveSphere", double.class, double.class, double.class, double.class);
            }
            net.minecraft.world.phys.Vec3 px = (net.minecraft.world.phys.Vec3) hitWorldToPixel.invoke(null, mob, standingPoint);
            int n = (Integer) carveSphereM.invoke(body, px.x, px.y, px.z, radius);
            syncMob(mob, body);
            return n;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.error("[fakedeath] could not carve the wound: {}", e.toString());
            return -1;
        }
    }

    public static boolean crawling(Mob mob) {
        if (!PIXELGORE || !initCrawl()) return false;
        try {
            Object b = bodyOf(mob);
            return b != null && (Boolean) isCrawlingM.invoke(b);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Which part of a CRAWLING zombie a line of fire meets, from PixelGore's own boxes of the crawling pose (the ones the
     * visible body is drawn with and its hit zones use): 1 = head, 0 = anything else, -1 = unknown. The hitbox of the
     * entity itself is the standing one, so a height inside it says nothing about where the head is.
     */
    public static int crawlZone(Mob mob, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to) {
        if (!PIXELGORE || !initCrawl()) return -1;
        try {
            int n = parts.length;
            net.minecraft.world.phys.AABB[] boxes = new net.minecraft.world.phys.AABB[n];
            boolean[] head = new boolean[n];
            for (int i = 0; i < n; i++) {
                boxes[i] = (net.minecraft.world.phys.AABB) partBoxM.invoke(null, mob, parts[i]);
                head[i] = parts[i].toString().equalsIgnoreCase("HEAD");
            }
            double bestT = Double.MAX_VALUE;
            int zone = -1;
            for (int i = 0; i < n; i++) {
                if (boxes[i] == null) continue;
                java.util.Optional<net.minecraft.world.phys.Vec3> c = boxes[i].inflate(0.03).clip(from, to);
                if (c.isEmpty()) continue;
                double t = c.get().distanceTo(from);
                if (t < bestT - 0.06 || (head[i] && t < bestT + 0.06)) {   // the first part the line meets; the head wins a tie
                    bestT = Math.min(bestT, t);
                    zone = head[i] ? 1 : 0;
                }
            }
            if (zone >= 0) return zone;
            // The line grazes (the damage still arrived through a hit zone): the closest part along it decides.
            net.minecraft.world.phys.Vec3 d = to.subtract(from);
            double len = d.length();
            if (len < 1.0E-6) return -1;
            double bestD = 0.8, step = Math.max(0.05, len / 400.0);
            for (double s = 0.0; s <= len; s += step) {
                net.minecraft.world.phys.Vec3 p = from.add(d.scale(s / len));
                for (int i = 0; i < n; i++) {
                    if (boxes[i] == null) continue;
                    double dist = boxDistance(boxes[i], p) - (head[i] ? 0.03 : 0.0);
                    if (dist < bestD) { bestD = dist; zone = head[i] ? 1 : 0; }
                }
            }
            return zone;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    private static double boxDistance(net.minecraft.world.phys.AABB b, net.minecraft.world.phys.Vec3 p) {
        double dx = Math.max(Math.max(b.minX - p.x, 0.0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0.0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0.0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static long[][] saveGrids(Object body, boolean legs) throws ReflectiveOperationException {
        long[][] out = new long[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            if (isLeg(parts[i]) != legs) continue;
            Object g = grid.invoke(body, parts[i]);
            if (g != null) out[i] = ((long[]) gridToLong.invoke(g)).clone();
        }
        return out;
    }

    private static void restoreGrids(Object body, long[][] saved) throws ReflectiveOperationException {
        for (int i = 0; i < parts.length; i++) {
            if (saved[i] == null) continue;
            Object g = grid.invoke(body, parts[i]);
            if (g != null) gridFromLong.invoke(g, (Object) saved[i]);
        }
    }

    private static boolean canGetUp(Mob mob) {
        if (!mob.onGround() || mob.isInWaterOrBubble() || mob.isPassenger() || mob.isNoAi()) return false;
        if (mob.getPersistentData().getBoolean("zombieai_rising") || HeadStagger.active(mob)) return false;
        PerceptionGoal g = PerceptionGoal.of(mob);
        return g == null || !g.isScreaming();
    }

    /**
     * A crawling zombie heals its LEGS after the heal delay (counted from when it was first seen crawling or hurt last, whichever
     * is later). The moment PixelGore lets the legs carry it again, the get-up animation starts in the same tick, so there is no
     * snap from crawling to standing. If the growth has not ended the crawl after {@link #CRAWL_HARD_CAP_SECONDS} the legs are
     * made whole at once: a crawler never stays down for ever.
     */
    private static void crawlHeal(Mob mob, Object body, CompoundTag d) throws ReflectiveOperationException {
        long now = mob.level().getGameTime();
        if (!d.contains(K_CRAWL)) d.putLong(K_CRAWL, now);
        long since = d.getLong(K_CRAWL);
        long last = lastDamage.getLong(body);
        long delay = ZombieAIConfig.BODY_HEAL_DELAY_SECONDS.get() * 20L;
        long from = last > 0L && last <= now ? Math.max(since, last) : since;   // a hit restarts the wait
        if (now - from < delay) {
            logCrawl(mob, body, "waiting for the heal delay");
            return;
        }
        boolean forced = now - since > delay + CRAWL_HARD_CAP_SECONDS * 20L;
        int grown = 0;
        if (forced) {
            fillLegs(body);
        } else {
            // The same speed as the ordinary body healing (bodyHealVoxelsPerSecond), and in the order of a body: the torso
            // first, the legs only once the torso is whole again.
            int budget = Math.max(1, voxelsPerStep());
            Object form = formM.invoke(body);
            grown = growParts(body, form, false, budget);
            if (grown < budget) grown += growParts(body, form, true, budget - grown);
            if (grown > 0) touched(body);
        }
        logCrawl(mob, body, forced ? "legs made whole (hard cap)" : "healed " + grown + " voxels (torso first, then the legs)");
        if ((Boolean) isCrawlingM.invoke(body)) return;          // still crawling: the next step goes on
        d.remove(K_CRAWL);
        syncMob(mob, body);                                      // the healed legs reach the clients in this very tick ...
        boolean ok = canGetUp(mob);
        ZombieAIMod.LOGGER.info("[crawl] {} can walk again: {}", mob.getUUID(), ok ? "get-up starts" : "stands without the animation (busy / in water)");
        if (ok) UndreadEvents.startLiveRise(mob, RiseMath.STOMACH);   // ... together with the get-up
    }

    private static void touched(Object body) throws ReflectiveOperationException {
        dirtyF.setBoolean(body, true);
        revF.setInt(body, revF.getInt(body) + 1);
    }

    /** Both legs whole again at once. @return voxels in the legs afterwards */
    private static int fillLegs(Object body) throws ReflectiveOperationException {
        Object form = formM.invoke(body);
        @SuppressWarnings("unchecked")
        java.util.Map<Object, Object> grids = (java.util.Map<Object, Object>) gridsF.get(body);
        for (Object p : parts) {
            if (isLeg(p)) grids.put(p, createGridM.invoke(form, p));
        }
        touched(body);
        return 0;
    }

    /**
     * Grows missing voxels back: of the torso (legs = false) or of the legs (legs = true), the lower end first. PixelGore lets a
     * zombie walk again only when the hip layers of a leg are filled, so it stands up when its legs are (nearly) whole, not on
     * a stump. Works on a part that is gone completely too (PixelGore's own growth cannot start from nothing).
     * @return voxels grown (less than {@code want} means this part is whole)
     */
    private static int growParts(Object body, Object form, boolean legs, int want) throws ReflectiveOperationException {
        int left = want;
        for (Object p : parts) {
            boolean isTorso = p.toString().equalsIgnoreCase("TORSO");
            if (left <= 0 || (legs ? !isLeg(p) : !isTorso)) continue;
            Object g = grid.invoke(body, p);
            if (g == null) continue;
            int w = partW.getInt(p), h = partH.getInt(p), dd = partD.getInt(p);
            for (int y = h - 1; y >= 0 && left > 0; y--) {
                for (int x = 0; x < w && left > 0; x++) {
                    for (int z = 0; z < dd && left > 0; z++) {
                        if ((Boolean) formContains.invoke(form, p, x, y, z) && !(Boolean) gridGet.invoke(g, x, y, z)) {
                            gridSet.invoke(g, x, y, z);
                            left--;
                        }
                    }
                }
            }
        }
        return want - left;
    }

    /** For /zombieai test crawl: takes one leg off a zombie so it crawls. @return true when it now crawls */
    public static boolean makeCrawler(Mob mob) {
        if (!PIXELGORE || !initCrawl()) return false;
        try {
            Object body = bodyOf(mob);
            if (body == null) return false;
            for (Object p : parts) {
                if (!isLeg(p)) continue;
                Object g = grid.invoke(body, p);
                if (g == null) continue;
                long[] words = (long[]) gridToLong.invoke(g);
                gridFromLong.invoke(g, (Object) new long[words.length]);   // the whole leg is gone
                break;
            }
            touched(body);
            syncMob(mob, body);
            return (Boolean) isCrawlingM.invoke(body);
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.warn("[crawl] could not take a leg off", e);
            return false;
        }
    }

    private static void logCrawl(Mob mob, Object body, String what) {
        if (mob.tickCount % 100 >= 10) return;   // about every 5 seconds per zombie
        try {
            StringBuilder sb = new StringBuilder();
            for (Object p : parts) {
                if (!isLeg(p)) continue;
                Object g = grid.invoke(body, p);
                sb.append(' ').append(p).append('=').append(g == null ? -1 : (Integer) count.invoke(g));
            }
            ZombieAIMod.LOGGER.info("[crawl] {} crawling, {} (leg voxels:{})", mob.getUUID(), what, sb);
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    /** Called every tick on the server for zombies / husks; works every 10th tick. */
    public static void tick(Mob mob) {
        if (!PIXELGORE || !mob.isAlive()) return;
        if ((mob.tickCount + mob.getId()) % 10 != 0) return;
        boolean heal = ZombieAIConfig.BODY_HEAL_ENABLED.get(), recover = ZombieAIConfig.CRAWL_RECOVER_ENABLED.get();
        if ((!heal && !recover) || !init()) return;
        try {
            Object body = bodyOf(mob);
            if (body == null) return;
            CompoundTag d = mob.getPersistentData();
            boolean crawling = false;
            if (recover && initCrawl()) {
                try {
                    crawling = (Boolean) isCrawlingM.invoke(body);
                    if (crawling) crawlHeal(mob, body, d);   // only the legs grow, until it can walk again
                    else if (d.contains(K_CRAWL)) d.remove(K_CRAWL);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    if (mob.tickCount % 200 < 10) ZombieAIMod.LOGGER.warn("[crawl] a recovery step failed (tried again later)", e);
                }
                if (crawling) return;
            }
            if (!heal) return;
            trackParts(body, d);
            int cur = count(body);
            int full = Math.max(d.getInt(K_FULL), cur);
            int low = d.contains(K_LOW) ? Math.min(d.getInt(K_LOW), cur) : cur;
            d.putInt(K_FULL, full);
            d.putInt(K_LOW, low);
            long last = lastDamage.getLong(body);
            if (last != 0L && mob.level().getGameTime() - last < ZombieAIConfig.BODY_HEAL_DELAY_SECONDS.get() * 20L) return;
            healLimited(body, voxelsPerStep(), full, low);   // marks the body dirty; PixelGore syncs it
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            ZombieAIMod.LOGGER.warn("PixelGore body healing stopped: {}", e.toString());
        }
    }
}
