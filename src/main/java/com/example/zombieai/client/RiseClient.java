package com.example.zombieai.client;

import com.example.zombieai.ai.RiseMath;
import com.example.zombieai.net.RisePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;

import java.util.HashMap;
import java.util.Map;

/**
 * Get-up animations, part by part. Side view of the body in the "L frame" (origin = where the zombie stands, y up,
 * z BACK, the zombie looks to -z). A part's angle a is how far its top leans backwards (0 upright, 90 lying on its back,
 * -90 lying on its stomach). Everything is attached: hips -> torso (neck) -> head / shoulders -> arms; legs hang on the hips.
 * Variants: 0 normal, 1 stomach, 2 broken legs on the back, 3 broken legs on the stomach, 4 headshot fall + short get-up (see RiseMath).
 */
public final class RiseClient {
    private RiseClient() {}

    private static final class Rise { long start; int total, variant, seed; double x, z; float roll; float[] limbs; boolean live; double ox, oy, oz; float yaw; boolean hasOrigin; }
    private static final Map<Integer, Rise> MAP = new HashMap<>();

    public static void accept(RisePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Rise r = new Rise();
        r.start = mc.level.getGameTime();
        r.variant = Mth.clamp(p.variant, 0, 10);
        r.total = RiseMath.isProcedural(r.variant) ? Math.max(20, p.ticks) : RiseMath.total(r.variant);
        r.seed = p.seed;
        r.limbs = p.limbs;
        r.live = p.live;
        r.roll = p.roll;
        r.hasOrigin = !Double.isNaN(p.ox);
        if (r.hasOrigin) { r.ox = p.ox; r.oy = p.oy; r.oz = p.oz; r.yaw = p.yaw; }
        var e = mc.level.getEntity(p.entityId);
        if (e != null) { r.x = e.getX(); r.z = e.getZ(); }
        if (MAP.size() > 64) MAP.clear();
        MAP.put(p.entityId, r);
        if (mc.player != null) {
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("[getup build fd9] variant " + r.variant
                    + (r.limbs == null ? ", NO ragdoll limbs (tidy start)" : ", ragdoll limbs received") + ", roll " + Math.round(r.roll)
                    + ", " + r.total + " ticks" + (r.live ? ", from live body" : "")), false);
        }
    }

    /** Cheap check for render code that only needs to know whether a rise is running (no allocation). */
    public static boolean active(LivingEntity e) { return !MAP.isEmpty() && MAP.containsKey(e.getId()); }

    /** Ids of the entities that have a rise running (a copy), empty when none. */
    public static java.util.Set<Integer> ids() { return MAP.isEmpty() ? java.util.Collections.emptySet() : new java.util.HashSet<>(MAP.keySet()); }

    public static final class Time {
        public float t;
        public int variant;
        public float[] limbs; // where the limbs were when it fell (procedural get-up)
        public int seed;      // of the procedural get-up
        public float roll;    // degrees the body started turned onto its side
        public boolean live;  // starts from the zombie's own live body: fade in from the pose it is drawn in
        public int total;     // ticks in all
        public boolean hold;  // the last pose is held (broken legs), no fade out
        public boolean hasOrigin;
        public double ox, oy, oz;   // where the server put the zombie for this get-up
        public float yaw;
        public float moved;   // blocks the entity has really moved since the start (it crawls forward on the server)
    }

    /** The running rise of this entity, or null. Broken-leg get-ups hold their last pose until the crawl starts. */
    public static Time time(LivingEntity e, float partial) {
        Rise r = MAP.get(e.getId());
        if (r == null) return null;
        if (RiseMath.isFall(r.variant) && e.isDeadOrDying()) { MAP.remove(e.getId()); return null; }
        float t = (e.level().getGameTime() - r.start) + partial;
        if (t >= r.total) {
            boolean hold = RiseMath.broken(r.variant) && e.getPose() != Pose.SWIMMING && t < r.total + 100;
            if (!hold) { MAP.remove(e.getId()); return null; }
            t = r.total - 0.01F;
        }
        Time o = new Time();
        o.t = Math.max(0.0F, t);
        o.variant = r.variant;
        o.roll = r.roll;
        o.seed = r.seed;
        o.limbs = r.limbs;
        o.hasOrigin = r.hasOrigin; o.ox = r.ox; o.oy = r.oy; o.oz = r.oz; o.yaw = r.yaw;
        o.live = r.live;
        o.total = r.total;
        o.hold = RiseMath.broken(r.variant);
        o.moved = (float) Math.hypot(e.getX() - r.x, e.getZ() - r.z);
        return o;
    }
}
