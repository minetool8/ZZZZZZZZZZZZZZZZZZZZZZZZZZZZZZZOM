package com.example.zombieai.client;

import com.example.zombieai.net.FakeDeathPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Client side of the physics fake death. The server sends the part poses of the zombie's PixelGore ragdoll; every part is drawn through
 * the zombie's own model: for each part, where its joint is now and how it has turned since the standing pose the ragdoll was built
 * in (which is also exactly the pose the zombie was drawn in), so the zombie keeps its model, skin and proportions.
 */
public final class FakeDeathClient {
    private FakeDeathClient() {}

    // PixelGore's BodyPart ordinals
    private static final int HEAD = 0, TORSO = 1, R_ARM = 2, L_ARM = 3, R_LEG = 4, L_LEG = 5, PARTS = 6;
    // joint of every part in the standing zombie: right, up, back (blocks at scale 1)
    private static final float[][] JOINT = {{0.0F, 1.5F, 0.0F}, {0.0F, 1.5F, 0.0F}, {0.3125F, 1.375F, 0.0F}, {-0.3125F, 1.375F, 0.0F}, {0.119F, 0.75F, 0.0F}, {-0.119F, 0.75F, 0.0F}};
    // the model parts of RiseRender (0 right leg, 1 left leg, 2 body, 3 right arm, 4 left arm, 5 head, 6 hat) -> ragdoll part
    private static final int[] MODEL_TO_PART = {R_LEG, L_LEG, TORSO, R_ARM, L_ARM, HEAD, HEAD};

    private static final class Ragdoll {
        final Quaternionf[] refQ = new Quaternionf[PARTS];
        final Vec3[] refT = new Vec3[PARTS], lever = new Vec3[PARTS], neckOff = new Vec3[PARTS];   // neckOff: the joint's place on the standing torso, from the neck   // lever: from the part's centre to its joint, in the standing pose
        int[] cur, prev;
        int curMask, prevMask;
        Vec3 curC, prevC;
        long updTick, beginTick, endTick;
        float yaw0;
    }

    private static final Map<Integer, Ragdoll> MAP = new HashMap<>();
    private static final Map<Integer, Ragdoll> ENDED = new HashMap<>();   // the ragdoll that just ended: the get-up fades out of its last pose

    /** The yaw the ragdoll was made with (the zombie is drawn with it all the time it lies there). */
    public static float yaw(LivingEntity e) { Ragdoll r = MAP.get(e.getId()); return r == null ? e.yBodyRot : r.yaw0; }

    /** 0..1: how far the fall has come (the first ticks fade in from the pose the zombie was drawn in standing). */
    public static float fallIn(LivingEntity e, float pt) {
        Ragdoll r = MAP.get(e.getId());
        Minecraft mc = Minecraft.getInstance();
        if (r == null || mc.level == null) return 1.0F;
        float u = (mc.level.getGameTime() - r.beginTick + pt) / 5.0F;
        return u >= 1.0F ? 1.0F : u * u * (3.0F - 2.0F * u);
    }

    public static boolean active(LivingEntity e) { return !MAP.isEmpty() && MAP.containsKey(e.getId()); }

    public static void accept(FakeDeathPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (p.type == FakeDeathPacket.END) {
            Ragdoll done = MAP.remove(p.entityId);
            if (done != null) { done.endTick = mc.level.getGameTime(); if (ENDED.size() > 32) ENDED.clear(); ENDED.put(p.entityId, done); }
            return;
        }
        Vec3 c = new Vec3(p.cx, p.cy, p.cz);
        Ragdoll r = MAP.get(p.entityId);
        if (p.type == FakeDeathPacket.BEGIN) {
            boolean fresh = r == null;
            if (fresh) r = new Ragdoll();
            r.yaw0 = p.yaw;
            double yr = Math.toRadians(p.yaw);
            Vec3 right = new Vec3(-Math.cos(yr), 0.0, -Math.sin(yr)), back = new Vec3(Math.sin(yr), 0.0, -Math.cos(yr));
            Vec3 feet = new Vec3(p.fx, p.fy, p.fz);
            for (int o = 0; o < PARTS; o++) {
                if (!has(p.mask, p.data, o)) continue;
                Vec3 t = pos(c, p.data, o);
                r.refT[o] = t;
                r.refQ[o] = quat(p.data, o);
                // the joint of the standing zombie, relative to the centre the ragdoll was made around (the zombie stood at feet,
                // the centre 0.98 above); the side is whichever matches the segment (PixelGore's body may be mirrored)
                Vec3 centre0 = feet.add(0.0, 0.98, 0.0);
                float[] j = JOINT[o];
                Vec3 a = joint(feet, right, back, j[0], j[1], j[2], p.scale).subtract(centre0), b = joint(feet, right, back, -j[0], j[1], j[2], p.scale).subtract(centre0);
                Vec3 off = t.subtract(c);
                Vec3 jw = a.distanceToSqr(off) <= b.distanceToSqr(off) ? a : b;   // the joint, relative to the centre
                r.lever[o] = jw.subtract(off);
                Vec3 neck = feet.add(0.0, 1.5 * p.scale, 0.0).subtract(centre0);
                r.neckOff[o] = jw.subtract(neck);
            }
            if (fresh) { r.beginTick = mc.level.getGameTime(); }
            if (fresh) { r.cur = p.data; r.curMask = p.mask; r.curC = c; r.prev = p.data; r.prevMask = p.mask; r.prevC = c; r.updTick = mc.level.getGameTime(); }
            MAP.put(p.entityId, r);
            return;
        }
        if (r == null || r.cur == null) return;   // the begin has not arrived (yet)
        r.prev = r.cur; r.prevMask = r.curMask; r.prevC = r.curC;
        r.cur = p.data; r.curMask = p.mask; r.curC = c;
        r.updTick = mc.level.getGameTime();
    }

    private static Vec3 joint(Vec3 feet, Vec3 right, Vec3 back, float lat, float up, float bk, float sc) {
        return feet.add(right.scale(lat * sc)).add(0.0, up * sc, 0.0).add(back.scale(bk * sc));
    }

    private static boolean has(int mask, int[] d, int o) { return (mask & (1 << o)) != 0 && d.length >= (o + 1) * 7; }

    private static Vec3 pos(Vec3 c, int[] d, int o) { return c.add(d[o * 7] / 4096.0, d[o * 7 + 1] / 4096.0, d[o * 7 + 2] / 4096.0); }

    private static Quaternionf quat(int[] d, int o) {
        Quaternionf q = new Quaternionf(d[o * 7 + 3] / 32767.0F, d[o * 7 + 4] / 32767.0F, d[o * 7 + 5] / 32767.0F, d[o * 7 + 6] / 32767.0F);
        return q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w > 1.0E-6F ? q.normalize() : q.identity();
    }

    private static final float[] SGN = {-1.0F, -1.0F, 1.0F};

    /**
     * Writes the pose of every model part (x, y, z, xRot, yRot, zRot in the model's own terms, the same as RiseRender.joint does) into
     * out[7][6]. bodyYaw = the yaw the zombie is drawn with, sc = its scale. false: not enough data (the zombie is drawn as usual).
     */
    public static boolean fill(LivingEntity e, float pt, float bodyYaw, float sc, float[][] out) {
        Ragdoll r = MAP.get(e.getId());
        Minecraft mc = Minecraft.getInstance();
        if (r == null || r.cur == null || mc.level == null) return false;
        float a = Mth.clamp((float) (mc.level.getGameTime() - r.updTick) + pt, 0.0F, 1.0F);
        return fillFrom(r, a, e.getPosition(pt), bodyYaw, sc, out);
    }

    /**
     * The last pose of a ragdoll that has just ended, in the terms of the get-up that follows it (its origin and yaw): the get-up blends
     * from it over its first ticks, so that what was drawn a tick ago and what is drawn now can never be far apart.
     */
    public static boolean fillEnded(LivingEntity e, Vec3 origin, float bodyYaw, float sc, float[][] out) {
        Ragdoll r = ENDED.get(e.getId());
        Minecraft mc = Minecraft.getInstance();
        if (r == null || r.cur == null || mc.level == null) return false;
        if (mc.level.getGameTime() - r.endTick > 12) { ENDED.remove(e.getId()); return false; }
        return fillFrom(r, 1.0F, origin, bodyYaw, sc, out);
    }

    private static boolean fillFrom(Ragdoll r, float a, Vec3 origin, float bodyYaw, float sc, float[][] out) {
        double yr = Math.toRadians(bodyYaw);
        double rx = -Math.cos(yr), rz = -Math.sin(yr), bx = Math.sin(yr), bz = -Math.cos(yr);
        Vector3f[] axis = {new Vector3f((float) rx, 0.0F, (float) rz), new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f((float) bx, 0.0F, (float) bz)};
        int tp = TORSO;
        if (r.refQ[tp] == null || !has(r.curMask, r.cur, tp)) return false;
        Quaternionf[] dq = new Quaternionf[PARTS];
        Vec3[] tNow = new Vec3[PARTS];
        for (int o = 0; o < PARTS; o++) {
            if (r.refQ[o] == null || !has(r.curMask, r.cur, o)) continue;
            boolean pv = has(r.prevMask, r.prev, o);
            Vec3 t1 = pos(r.curC, r.cur, o), t0 = pv ? pos(r.prevC, r.prev, o) : t1;
            tNow[o] = t0.add(t1.subtract(t0).scale(a));
            Quaternionf q1 = quat(r.cur, o), q = pv ? quat(r.prev, o).slerp(q1, a) : q1;
            dq[o] = new Quaternionf(q).mul(new Quaternionf(r.refQ[o]).invert());   // the turn since the standing pose
        }
        // the neck: where the torso's joint is now. Every other joint sits on the torso (a shoulder, a hip, the neck are points of the torso),
        // so limbs stay attached to the body whatever the ragdoll's own joints do (stretch, soft constraints); each limb still turns by its own part's rotation.
        Vector3f lt = dq[tp].transform(new Vector3f((float) r.lever[tp].x, (float) r.lever[tp].y, (float) r.lever[tp].z));
        Vec3 neckNow = tNow[tp].add(lt.x, lt.y, lt.z);
        for (int i = 0; i < 7; i++) {
            int o = MODEL_TO_PART[i];
            Quaternionf d = dq[o] != null ? dq[o] : dq[tp];   // a part that is gone follows the torso
            Vec3 pivot;
            if (o == tp) pivot = neckNow.subtract(origin);
            else {
                Vector3f no = dq[tp].transform(new Vector3f((float) r.neckOff[o].x, (float) r.neckOff[o].y, (float) r.neckOff[o].z));
                pivot = neckNow.add(no.x, no.y, no.z).subtract(origin);
            }
            float px = (float) (pivot.x * rx + pivot.z * rz) / sc, py = (float) pivot.y / sc, pz = (float) (pivot.x * bx + pivot.z * bz) / sc;
            float[][] R = new float[3][3];
            for (int j = 0; j < 3; j++) {
                Vector3f v = d.transform(new Vector3f(axis[j]));
                for (int k = 0; k < 3; k++) R[k][j] = axis[k].dot(v);
            }
            float[][] M = new float[3][3];
            for (int k = 0; k < 3; k++) for (int j = 0; j < 3; j++) M[k][j] = SGN[k] * SGN[j] * R[k][j];
            float[] m = out[i];
            m[0] = -16.0F * px;
            m[1] = 24.016F - 16.0F * py;
            m[2] = 16.0F * pz;
            float sb = Mth.clamp(-M[2][0], -1.0F, 1.0F);
            m[4] = (float) Math.asin(sb);
            if (Math.abs(sb) < 0.9999F) { m[3] = (float) Math.atan2(M[2][1], M[2][2]); m[5] = (float) Math.atan2(M[1][0], M[0][0]); }
            else { m[3] = (float) Math.atan2(-M[1][2], M[1][1]); m[5] = 0.0F; }
        }
        return true;
    }
}
