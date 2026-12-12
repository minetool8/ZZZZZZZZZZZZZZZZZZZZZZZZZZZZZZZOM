package com.example.zombieai.ai;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the zombie's body really is while it falls / gets up: the SAME pose the client draws ({@link RisePose}) turned
 * into world coordinates. Two things come out of it:
 *  - a hitbox that tightly wraps the animated body (used for projectile / melee / gun collision on both sides), and
 *  - capsules for the head, torso, arms and legs, so a hit is classified by the part of the animated body it touched
 *    (a head lying on the ground is still the head).
 * Pure math + Mob getters: usable on the server and on the client.
 */
public final class BodyBox {
    private BodyBox() {}

    public static final float HEAD_LEN = 0.5F, ARM_LEN = 0.75F;

    /** A point on the animated body and the zone (1 head, 0 body) it is in. */
    public record Contact(Vec3 pos, int zone) {}

    private static final java.util.Map<Mob, Body> CURRENT = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The animated body this mob currently has (its hitbox follows it), or null while it stands / walks normally. */
    public static Body bodyOf(Mob mob) { return CURRENT.get(mob); }

    /** Makes the mob's real hitbox the animated body. Call every tick while the pose plays (server AND client). */
    public static void apply(Mob mob, int variant, float t, float moved) {
        apply(mob, variant, t, moved, 0.0F, 0, null);
    }

    /** With what makes a procedural get-up different for each zombie (side roll, seed, where the limbs were), so the box is the body as drawn. */
    public static void apply(Mob mob, int variant, float t, float moved, float startRoll, int seed, float[] limbs) {
        Body b = of(mob, variant, t, moved, startRoll, seed, limbs);
        mob.setBoundingBox(b.box);
        CURRENT.put(mob, b);
    }

    /** The ordinary (symmetric) hitbox for where the mob stands, with the zombieai size scale. */
    public static AABB normalBox(Mob mob) {
        net.minecraft.world.entity.EntityDimensions d = mob.getDimensions(mob.getPose());
        if (ZombieScale.applies(mob)) d = d.scale(ZombieScale.of(mob));
        return d.makeBoundingBox(mob.position());
    }

    /** Back to the ordinary box before the mob is moved (Entity.move re-centres the position on the box). */
    public static void resetBox(Mob mob) {
        mob.setBoundingBox(normalBox(mob));
    }

    /** Back to the normal hitbox (the pose is over). */
    public static void clear(Mob mob) {
        if (CURRENT.remove(mob) != null) resetBox(mob);
    }

    /** One round bone of the body: a segment from a to b with a radius. */
    public record Bone(Vec3 a, Vec3 b, double r) {
        public double distanceTo(Vec3 p) {
            Vec3 ab = b.subtract(a);
            double l2 = ab.lengthSqr();
            double t = l2 < 1.0E-9 ? 0.0 : Mth.clamp(p.subtract(a).dot(ab) / l2, 0.0, 1.0);
            return p.distanceTo(a.add(ab.scale(t))) - r;
        }
    }

    public static final class Body {
        public Bone head, torso;
        public Bone[] arms = new Bone[2], legs = new Bone[2];
        public AABB box;

        /** Walks a ray through the animated body: where it first touches a bone (or, if it only grazes, its closest approach). */
        public Contact trace(Vec3 from, Vec3 to) {
            Vec3 dir = to.subtract(from);
            double len = dir.length();
            if (len < 1.0E-6) return new Contact(from, zone(from));
            Vec3 d = dir.scale(1.0 / len);
            double start = 0.0, end = len;
            AABB big = box.inflate(0.15);
            if (!big.contains(from)) {
                java.util.Optional<Vec3> in = big.clip(from, to);
                if (in.isEmpty()) {
                    Vec3 q = from.add(d.scale(Math.min(len, 1.0)));
                    return new Contact(q, zone(q));
                }
                start = in.get().distanceTo(from);
                java.util.Optional<Vec3> out = big.clip(to, from);
                end = out.isPresent() ? out.get().distanceTo(from) : len;
            }
            Vec3 bestP = from.add(d.scale(start));
            double bestD = Double.MAX_VALUE;
            for (double s = start; s <= end + 1.0E-6; s += 0.03) {
                Vec3 p = from.add(d.scale(s));
                double dist = nearest(p);
                if (dist <= 0.0) return new Contact(p, zone(p));
                if (dist < bestD) { bestD = dist; bestP = p; }
            }
            return new Contact(bestP, zone(bestP));
        }

        private double nearest(Vec3 p) {
            return Math.min(Math.min(Math.min(head.distanceTo(p), torso.distanceTo(p)), Math.min(arms[0].distanceTo(p), arms[1].distanceTo(p))),
                    Math.min(legs[0].distanceTo(p), legs[1].distanceTo(p)));
        }

        /** 1 = head, 0 = anything else of the body. The bone closest to the point wins; the head wins ties. */
        public int zone(Vec3 p) {
            double dh = head.distanceTo(p);
            double best = Math.min(Math.min(torso.distanceTo(p), arms[0].distanceTo(p)), Math.min(arms[1].distanceTo(p),
                    Math.min(legs[0].distanceTo(p), legs[1].distanceTo(p))));
            return dh <= best + 0.04 ? 1 : 0;
        }
    }

    /** Scale the model is drawn with (same as the client's pose draw). */
    public static float scaleOf(Mob mob) {
        return ZombieScale.of(mob) * (mob instanceof Husk ? 1.0625F : 1.0F);
    }

    /**
     * @param variant the get-up / fall variant playing
     * @param t       ticks into it
     * @param moved   blocks the zombie has really moved since the pose started (crawling get-ups move forward on the
     *                server; the pose is anchored to where it started)
     */
    public static Body of(Mob mob, int variant, float t, float moved) {
        return of(mob, variant, t, moved, 0.0F, 0, null);
    }

    public static Body of(Mob mob, int variant, float t, float moved, float startRoll, int seed, float[] limbs) {
        RisePose.Out o = RisePose.pose(variant, t, startRoll, seed, limbs);
        float dz = RiseMath.isFall(variant) ? 0.0F : moved;
        float sg = scaleOf(mob);
        double rad = Math.toRadians(mob.yBodyRot);
        double fx = -Math.sin(rad), fz = Math.cos(rad);        // the way it faces
        double rx = -Math.cos(rad), rz = -Math.sin(rad);       // its right hand
        double ox = mob.getX(), oy = mob.getY(), oz = mob.getZ();

        Body b = new Body();
        // L frame (x right, y up, z back) -> world
        final float roll = o.roll;
        java.util.function.BiFunction<double[], Double, Vec3> w = (p, unused) -> {
            double px = RisePose.rollX((float) p[0], (float) p[1], roll), py = RisePose.rollY((float) p[0], (float) p[1], roll);
            return new Vec3(ox + sg * (px * rx - p[2] * fx), oy + sg * py, oz + sg * (px * rz - p[2] * fz));
        };

        double[] hipC = {0.0, o.hipY, o.hipZ + dz};
        double[] neck = {0.0, o.neckY, o.neckZ + dz};
        double hr = Math.toRadians(o.head);
        double[] headTop = {0.0, o.neckY + HEAD_LEN * Math.cos(hr), o.neckZ + dz + HEAD_LEN * Math.sin(hr)};
        double rg = 1.0;   // radii are in model units; scaled below
        b.head = new Bone(w.apply(neck, 0.0), w.apply(headTop, 0.0), 0.27 * sg * rg);
        b.torso = new Bone(w.apply(hipC, 0.0), w.apply(neck, 0.0), 0.26 * sg * rg);
        for (int i = 0; i < 2; i++) {
            double side = i == 0 ? 1.0 : -1.0;
            double la = Math.toRadians(o.leg[i]);
            double[] hip = {side * 0.119, o.hipY, o.hipZ + dz};
            double[] foot = {side * 0.119, o.hipY - RisePose.LEG * Math.cos(la), o.hipZ + dz - RisePose.LEG * Math.sin(la)};
            b.legs[i] = new Bone(w.apply(hip, 0.0), w.apply(foot, 0.0), 0.15 * sg);
            double aa = Math.toRadians(o.arm[i]);
            double[] sh = {side * 0.3125, o.shoulderY[i], o.shoulderZ[i] + dz};
            double[] hand = {side * 0.3125, o.shoulderY[i] - ARM_LEN * Math.cos(aa), o.shoulderZ[i] + dz - ARM_LEN * Math.sin(aa)};
            b.arms[i] = new Bone(w.apply(sh, 0.0), w.apply(hand, 0.0), 0.15 * sg);
        }

        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        Bone[] all = {b.head, b.torso, b.arms[0], b.arms[1], b.legs[0], b.legs[1]};
        for (Bone bone : all) {
            for (Vec3 p : new Vec3[]{bone.a(), bone.b()}) {
                minX = Math.min(minX, p.x - bone.r()); maxX = Math.max(maxX, p.x + bone.r());
                minY = Math.min(minY, p.y - bone.r()); maxY = Math.max(maxY, p.y + bone.r());
                minZ = Math.min(minZ, p.z - bone.r()); maxZ = Math.max(maxZ, p.z + bone.r());
            }
        }
        minY = Math.max(minY, oy);                       // never below the floor it stands on
        maxY = Math.max(maxY, minY + 0.2);
        b.box = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        return b;
    }
}
