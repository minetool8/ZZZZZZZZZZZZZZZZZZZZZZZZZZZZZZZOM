package com.example.zombieai.ai;

import net.minecraft.util.Mth;

/**
 * The animated body shape of a zombie that is getting up / has fallen (pure math, no client classes, so the server
 * can use the very same pose the client draws: the hitbox follows it, see BodyBox).
 * Side view of the body in the "L frame" (origin = where the zombie stands, y up, z BACK, the zombie looks to -z).
 * A part's angle a is how far its top leans backwards (0 upright, 90 lying on its back, -90 on its stomach).
 * Variants: 0 normal, 1 stomach, 2 broken legs on the back, 3 broken legs on the stomach, 4 headshot fall + short get-up.
 */
public final class RisePose {
    private RisePose() {}

    public static final float LEG = 0.75F, TORSO = 0.75F, SHOULDER = 0.625F, GROUND = 0.13F;

    /** Pose, meters / degrees, L frame. Index 0 = right side, 1 = left side. */
    public static final class Out {
        public float hipY, hipZ, torso, head, headYaw, headRoll, neckY, neckZ;
        /** Whole-body roll about the forward axis, degrees: > 0 leans to its left, < 0 to its right (-90 = lying on its right side). */
        public float roll;
        public final float[] armRoll = new float[2];
        public final float[] leg = new float[2], arm = new float[2], armSplay = new float[2], legSplay = new float[2];
        public final float[] shoulderY = new float[2], shoulderZ = new float[2];
    }

    // ------------------------------------------------------------------------------------------ whole-body roll
    public static final float PIVOT_X = 0.25F, ROLL_LIFT = 0.08F;

    /** The roll pivots about the feet at first and about the lower edge of the body once it is on its side. */
    private static float pivot(float roll) { return PIVOT_X * c01(Math.abs(roll) / 25.0F) * (1.0F - c01((Math.abs(roll) - 90.0F) / 45.0F)) * Math.signum(-roll); }

    /** Where a point (x right, y up in the L frame) goes when the whole body rolls. */
    public static float rollX(float x, float y, float roll) {
        if (roll == 0.0F) return x;
        float p = pivot(roll), r = rad(roll);
        return p + (x - p) * Mth.cos(r) - y * Mth.sin(r);
    }

    public static float rollY(float x, float y, float roll) {
        if (roll == 0.0F) return y;
        float p = pivot(roll), r = rad(roll);
        return (x - p) * Mth.sin(r) + y * Mth.cos(r) + ROLL_LIFT * Math.abs(Mth.sin(r));
    }

    // ------------------------------------------------------------------------------------------ helpers
    public static float sm(float u) { return RiseMath.sm(u); }
    public static float c01(float u) { return Mth.clamp(u, 0.0F, 1.0F); }
    public static float rad(float d) { return d * Mth.DEG_TO_RAD; }
    public static float acosDeg(float v) { return (float) Math.toDegrees(Math.acos(Mth.clamp(v, -1.0F, 1.0F))); }

    /** Key frames time,value,time,value,... eased between (so the movement never snaps). */
    public static float k(float t, float... kv) {
        if (t <= kv[0]) return kv[1];
        for (int i = 0; i + 3 < kv.length; i += 2) {
            if (t < kv[i + 2]) return Mth.lerp(sm((t - kv[i]) / (kv[i + 2] - kv[i])), kv[i + 1], kv[i + 3]);
        }
        return kv[kv.length - 1];
    }

    /** Arm angle that points the arm from the shoulder (sy, sz) towards the point (ey, ez). */
    private static float reach(float sy, float sz, float ey, float ez) {
        return (float) Math.toDegrees(Math.atan2(-(ez - sz), -(ey - sy)));
    }

    /** Hip height for legs at angle a with the feet on the ground. */
    public static float hipFromLeg(float a) { return LEG * Mth.cos(rad(a)) + 0.125F * Mth.sin(rad(Math.abs(a))); }

    public static void chain(Out o) {
        float tr = rad(o.torso);
        o.neckY = o.hipY + TORSO * Mth.cos(tr);
        o.neckZ = o.hipZ + TORSO * Mth.sin(tr);
        for (int i = 0; i < 2; i++) {
            o.shoulderY[i] = o.hipY + SHOULDER * Mth.cos(tr);
            o.shoulderZ[i] = o.hipZ + SHOULDER * Mth.sin(tr);
        }
    }

    public static float headClamp(float a, float neckY) {
        float cmax = acosDeg((0.26F - neckY) / 0.25F);
        return a >= 0.0F ? Math.min(a, cmax) : -Math.min(-a, cmax);
    }

    /** A hanging arm: it lags behind the torso's movement and cannot go through the ground. */
    private static float hang(float sy, float lag, float sway) {
        return Math.max(acosDeg((sy - GROUND) / LEG), lag + sway);
    }

    /**
     * The pose of a get-up of a body that lay turned onto its side (startRoll degrees, see RisePacket): it starts there and
     * rolls onto its back / front while the get-up begins, so the first frame matches how the body lay and nothing snaps.
     * Only the get-ups that start on the back are turned (the stomach ones start face down, which has no side to turn to).
     */
    public static Out pose(int variant, float t, float startRoll) {
        if (RiseMath.isProcedural(variant)) return ProcPose.pose(front(variant), startRoll, 0, t, null, crippled(variant));
        Out o = pose(variant, t);
        if (startRoll != 0.0F && variant < 4) o.roll += startRoll * (1.0F - sm(t / 32.0F));
        return o;
    }

    /**
     * The same with the limbs as the ragdoll left them. The procedural get-ups work from them for their whole length; the prepared
     * ones (broken legs, and the plain ones when the procedural get-up is off) start from them and hand over to their key frames
     * limb by limb (see {@link #fromRagdoll}), so none of them ever starts from a pose of its own.
     */
    public static Out pose(int variant, float t, float startRoll, int seed, float[] limbs) {
        if (RiseMath.isProcedural(variant)) return ProcPose.pose(front(variant), startRoll, seed, t, limbs, crippled(variant));
        Out o = pose(variant, t, startRoll);
        if (limbs != null && limbs.length >= 10 && variant < RiseMath.HEADSHOT_FALL && t < SETTLE_END) return fromRagdoll(o, t, limbs, seed);
        return o;
    }

    static boolean front(int variant) { return variant == RiseMath.PROC_FRONT || variant == RiseMath.PROC_BROKEN; }

    static boolean crippled(int variant) { return variant == RiseMath.PROC_BROKEN; }

    /** Last tick at which a prepared get-up is still on its way from the ragdoll pose to its key frames. */
    private static final float SETTLE_END = 70.0F;

    /** 0..1, stable per (seed, k): every zombie sorts its limbs out in its own order. */
    private static float jit(int seed, int k) {
        int h = seed * 0x9E3779B1 + k * 0x85EBCA6B;
        h ^= h >>> 15; h *= 0x2C1B3C6D; h ^= h >>> 12;
        return (h & 0xFFFF) / 65535.0F;
    }

    private static float lerpAng(float w, float a, float b) {
        float d = (b - a) % 360.0F;
        if (d > 180.0F) d -= 360.0F; else if (d < -180.0F) d += 360.0F;
        return a + w * d;
    }

    /**
     * The pose of a prepared get-up while the limbs are still where the ragdoll left them: every part starts from its real
     * position and moves over to the key frames at its own moment (arms first, the head last, never all together).
     */
    private static Out fromRagdoll(Out o, float t, float[] limbs, int seed) {
        Out s = new Out();
        s.torso = limbs[0]; s.head = limbs[1];
        s.arm[0] = limbs[2]; s.arm[1] = limbs[3]; s.armSplay[0] = limbs[4]; s.armSplay[1] = limbs[5];
        s.leg[0] = limbs[6]; s.leg[1] = limbs[7]; s.legSplay[0] = limbs[8]; s.legSplay[1] = limbs[9];
        if (limbs.length >= 12) { s.headYaw = limbs[10]; s.headRoll = limbs[11]; }
        float floor = -Math.min(0.0F, TORSO * Mth.cos(rad(s.torso))) + 0.125F * Math.abs(Mth.sin(rad(s.torso)));
        s.hipY = Math.max(Math.max(hipFromLeg(s.leg[0]), hipFromLeg(s.leg[1])), floor);
        s.hipZ = 0.0F;

        float wT = sm((t - (3.0F + 8.0F * jit(seed, 0))) / 30.0F);
        float wH = sm((t - (10.0F + 10.0F * jit(seed, 1))) / 28.0F);
        float[] wA = {sm((t - (2.0F + 12.0F * jit(seed, 2))) / 26.0F), sm((t - (2.0F + 12.0F * jit(seed, 3))) / 26.0F)};
        float[] wL = {sm((t - (6.0F + 10.0F * jit(seed, 4))) / 32.0F), sm((t - (6.0F + 10.0F * jit(seed, 5))) / 32.0F)};
        float wHip = 0.5F * (wT + 0.5F * (wL[0] + wL[1]));

        Out r = new Out();
        r.roll = o.roll;
        r.hipY = Mth.lerp(wHip, s.hipY, o.hipY);
        r.hipZ = Mth.lerp(wHip, s.hipZ, o.hipZ);
        r.torso = Mth.lerp(wT, s.torso, o.torso);
        r.head = Mth.lerp(wH, s.head, o.head);
        r.headYaw = Mth.lerp(wH, s.headYaw, o.headYaw);
        r.headRoll = Mth.lerp(wH, s.headRoll, o.headRoll);
        chain(r);
        for (int i = 0; i < 2; i++) {
            r.arm[i] = Mth.lerp(wA[i], s.arm[i], o.arm[i]);
            r.armSplay[i] = lerpAng(wA[i], s.armSplay[i], o.armSplay[i]);
            r.armRoll[i] = o.armRoll[i] * wA[i];
            r.leg[i] = Mth.lerp(wL[i], s.leg[i], o.leg[i]);
            r.legSplay[i] = lerpAng(wL[i], s.legSplay[i], o.legSplay[i]);
        }
        return r;
    }

    /** The pose of tick t; the procedural get-ups also need the seed of the zombie (every one gets up differently). */
    public static Out pose(int variant, float t, float startRoll, int seed) {
        if (RiseMath.isProcedural(variant)) return ProcPose.pose(front(variant), startRoll, seed, t, null, crippled(variant));
        return pose(variant, t, startRoll);
    }

    public static Out pose(int variant, float t) {
        if (RiseMath.isProcedural(variant)) return ProcPose.pose(front(variant), 0.0F, 0, t, null, crippled(variant));
        Out o;
        switch (variant) {
            case 1: o = stomach(t); break;
            case 2: o = brokenBack(t); break;
            case 3: o = brokenStomach(t); break;
            case 4: o = fallRecover(t); break;
            case 5: o = sideFall(t, 0); break;
            case 6: o = sideFall(t, 1); break;
            case 7: o = sideFall(t, 2); break;
            default: o = normal(t); break;
        }
        life(o, variant, t);
        return o;
    }

    /** A short shaky burst (decaying wobble) that repeats every 'period' ticks. */
    private static float pulse(float t, float period, float len, float off) {
        float u = ((t + off) % period) / len;
        return u >= 1.0F ? 0.0F : (1.0F - u) * (1.0F - u) * Mth.sin(u * Mth.PI * 4.0F);
    }

    /**
     * Secondary motion on top of the key frames so the body never looks rigid: loose arms sway, limbs and head twitch, the head
     * lolls. Only joints that cannot detach are touched (rotations about shoulders, hips and neck), never the spine.
     */
    private static void life(Out o, int v, float t) {
        float total = RiseMath.total(v);
        float tail = RiseMath.broken(v) ? 1.0F : 1.0F - sm((t - (total - 24.0F)) / 24.0F);
        for (int i = 0; i < 2; i++) {
            float sg = i == 0 ? 1.0F : -1.0F;
            float a = sm((t - 5.0F * i) / 16.0F) * tail;   // the limbs do not wake up together
            // two unrelated slow waves per limb instead of one: the loose limbs never repeat themselves
            float wa = 0.65F * Mth.sin(0.21F * t + i * 2.4F) + 0.35F * Mth.sin(0.37F * t + i * 0.9F + 1.3F);
            float wb = 0.65F * Mth.sin(0.17F * t + i * 1.3F) + 0.35F * Mth.sin(0.29F * t + i * 2.2F + 0.4F);
            float wl = 0.65F * Mth.sin(0.15F * t + 1.9F * i) + 0.35F * Mth.sin(0.26F * t + 2.7F * i + 0.8F);
            o.armRoll[i] = sg * (4.0F * wa + 11.0F * pulse(t, 47.0F + 13.0F * i, 10.0F, 21.0F * i)) * a;
            o.armSplay[i] += sg * (5.0F * wb + 7.0F * pulse(t, 53.0F + 9.0F * i, 9.0F, 11.0F * i)) * a;
            o.legSplay[i] += sg * (2.5F * wl + 5.0F * pulse(t, 71.0F + 7.0F * i, 10.0F, 17.0F * i)) * a;
            // the arms and legs swing a little in the direction they hang, and a little later than the body: they have mass
            if (!RiseMath.broken(v)) o.arm[i] += 2.0F * Mth.sin(0.31F * t + 1.1F * i) * a * (1.0F - sm((t - 112.0F) / 20.0F));
        }
        float ah = sm((t - 10.0F) / 16.0F) * tail;
        o.headYaw += (10.0F * pulse(t, 61.0F, 10.0F, 7.0F) + 2.0F * Mth.sin(0.13F * t) + 1.5F * Mth.sin(0.31F * t + 0.6F)) * ah;
        o.headRoll += (5.0F * pulse(t, 53.0F, 8.0F, 19.0F) + 3.0F * Mth.sin(0.19F * t + 0.8F) + 1.5F * Mth.sin(0.41F * t)) * ah;
    }

    // ------------------------------------------------------------------------------------------ variation 1 (unchanged)
    private static float legAvg(float t) {
        float a = 90.0F - 20.0F * sm((t - 10.0F) / 30.0F);
        a -= 70.0F * sm((t - 40.0F) / 55.0F);
        a -= 3.0F * Mth.sin(Mth.PI * c01((t - 82.0F) / 24.0F));
        return a;
    }

    private static float hipY1(float t) { float a = rad(legAvg(t)); return LEG * Mth.cos(a) + 0.125F * Mth.sin(Math.max(0.0F, a)); }

    private static float torso1(float t) {
        float drag = acosDeg((GROUND - hipY1(t)) / TORSO);
        float a = Mth.lerp(sm((t - 70.0F) / 42.0F), drag, 0.0F);
        return a - 14.0F * Mth.sin(Mth.PI * c01((t - 96.0F) / 32.0F));
    }

    private static Out normal(float t) {
        Out o = new Out();
        float la = legAvg(t);
        o.hipY = hipY1(t);
        o.hipZ = LEG * Mth.sin(rad(la)) - LEG * (Mth.clamp(la, 0.0F, 90.0F) / 90.0F);   // the feet slide in under the hips
        float kick = sm((t - 12.0F) / 8.0F) * (1.0F - sm((t - 38.0F) / 10.0F));
        o.leg[0] = la + 14.0F * Mth.sin(t * 0.55F) * kick;
        o.leg[1] = la + 12.0F * Mth.sin(t * 0.50F + 1.3F) * kick;
        o.torso = torso1(t);
        chain(o);
        float lag = 0.9F * (o.torso - torso1(t - 6.0F));
        float sy = o.shoulderY[0];
        for (int i = 0; i < 2; i++) {
            float sway = 7.0F * Mth.sin(0.33F * t + i * 2.0F) * sm((t - 70.0F) / 20.0F);
            float h = Math.max(acosDeg((sy - GROUND) / LEG), hang(sy, lag, sway) + (i == 0 ? 0.0F : 3.0F));
            float u = sm((t - (112.0F + i * 5.0F)) / 28.0F);
            o.arm[i] = Mth.lerp(u, h, 80.0F) + 12.0F * Mth.sin(Mth.PI * u);
        }
        float h = Math.min(torso1(t - 7.0F), acosDeg((0.26F - o.neckY) / 0.25F));
        float uh = sm((t - 110.0F) / 30.0F);
        o.head = Mth.lerp(uh, h, 0.0F);
        float env = Mth.sin(Mth.PI * c01((t - 108.0F) / 36.0F));
        o.headYaw = 6.0F * Mth.sin(0.2F * t) * (1.0F - uh) + 28.0F * env * Mth.sin(0.45F * (t - 108.0F));
        o.headRoll = 8.0F * Mth.sin(0.25F * t) * sm((t - 60.0F) / 10.0F) * (1.0F - sm((t - 108.0F) / 10.0F));
        return o;
    }

    // ------------------------------------------------------------------------------------------ variation 2: stomach
    private static float legs2(float t) { return k(t, 0, -90, 60, -90, 122, -52, 164, 0); }
    private static float torso2(float t) { return k(t, 0, -90, 16, -90, 72, -40, 114, -40, 164, 0); }

    private static Out stomach(float t) {
        Out o = new Out();
        float la = legs2(t);
        o.hipY = hipFromLeg(la);
        o.hipZ = 0.0F;
        float w = sm((t - 60.0F) / 30.0F) * (1.0F - sm((t - 150.0F) / 20.0F));   // loose legs swing about
        for (int i = 0; i < 2; i++) {
            o.leg[i] = legs2(t - 5.0F * i) + 7.0F * w * Mth.sin(0.23F * t + i * 2.1F);
            o.legSplay[i] = (i == 0 ? 1 : -1) * 8.0F * sm((t - 60.0F) / 30.0F) * (1.0F - sm((t - 140.0F) / 24.0F));
        }
        o.torso = torso2(t) + 4.0F * Mth.sin(0.17F * t) * sm((t - 30.0F) / 20.0F) * (1.0F - sm((t - 140.0F) / 30.0F))
                - 5.0F * Mth.sin(Mth.PI * c01((t - 152.0F) / 28.0F));
        chain(o);
        float sy = o.shoulderY[0], sz = o.shoulderZ[0];
        float lag = 0.9F * (o.torso - torso2(t - 6.0F));
        for (int i = 0; i < 2; i++) {
            float ti = t - 4.0F * i;
            float plant = sm((ti - 14.0F) / 16.0F) * (1.0F - sm((ti - 112.0F) / 22.0F));
            float ik = reach(sy, sz, 0.08F, -0.95F);
            float sway = 7.0F * Mth.sin(0.3F * t + i * 2.3F) * sm((t - 110.0F) / 20.0F) * (1.0F - sm((t - 170.0F) / 20.0F));
            float hg = hang(sy, lag, sway);
            float base = Mth.lerp(sm((ti - 96.0F) / 16.0F), 80.0F, hg);
            float a = Mth.lerp(plant, base, ik);
            float up = sm((t - (176.0F + 6.0F * i)) / 26.0F);   // the arms wake up after the head has started
            o.arm[i] = Mth.lerp(up, a, 80.0F) + 10.0F * Mth.sin(Mth.PI * up);
        }
        float hh = torso2(t - 8.0F) - 62.0F * sm((t - 14.0F) / 30.0F);   // the head hangs
        hh = headClamp(hh, o.neckY);
        float uh = sm((t - 164.0F) / 30.0F);
        o.head = Mth.lerp(uh, hh, 0.0F);
        o.headRoll = 7.0F * Mth.sin(0.21F * t) * sm((t - 40.0F) / 20.0F) * (1.0F - uh);
        o.headYaw = 7.0F * Mth.sin(0.17F * t + 1.0F) * (1.0F - uh) + 22.0F * Mth.sin(Mth.PI * c01((t - 164.0F) / 26.0F)) * Mth.sin(0.4F * (t - 164.0F));
        return o;
    }

    // ------------------------------------------------------------------------------------------ variation 3: broken legs, on the back
    private static float torso3(float t) { return k(t, 0, 90, 18, 90, 46, 76, 100, 50, 142, 14, 156, 14, 196, -48); }

    private static Out brokenBack(float t) {
        Out o = new Out();
        o.hipY = 0.125F;
        o.hipZ = 0.0F;
        float move = sm((t - 40.0F) / 30.0F);
        for (int i = 0; i < 2; i++) {   // the legs are dead weight: they only shift when the hips are moved
            o.leg[i] = 90.0F + 3.0F * Mth.sin(0.19F * t + i * 1.7F) * move * Math.min(1.0F, Math.abs(torso3(t) - torso3(t - 4.0F)) * 0.6F + 0.2F);
            o.legSplay[i] = (i == 0 ? 1 : -1) * (6.0F + 8.0F * sm((t - 100.0F) / 60.0F));
        }
        o.torso = torso3(t) + 2.0F * Mth.sin(0.21F * t) * move;
        chain(o);
        float sy = o.shoulderY[0], sz = o.shoulderZ[0];
        float search = sm((t - 8.0F) / 10.0F) * (1.0F - sm((t - 44.0F) / 10.0F));   // the hands feel about on the ground
        for (int i = 0; i < 2; i++) {
            float plant = sm((t - (46.0F + 4.0F * i)) / 16.0F);
            float ez = k(t, 0, 0.5F, 128, 0.5F, 176, -0.55F);
            float ey = 0.08F + 0.25F * Mth.sin(Mth.PI * c01((t - 128.0F) / 48.0F));
            float ik = reach(sy, sz, ey, ez + o.hipZ);
            float a = Mth.lerp(plant, 90.0F, ik);
            o.arm[i] = Math.max(a, Mth.lerp(plant, acosDeg((sy - GROUND) / LEG), -90.0F));   // never through the ground
            o.armSplay[i] = (i == 0 ? 1 : -1) * (30.0F * Mth.sin(0.28F * t + i * Mth.PI) * search + 8.0F * (1.0F - plant));
        }
        float hh = torso3(t - 8.0F) - 25.0F * sm((t - 60.0F) / 40.0F) - 30.0F * sm((t - 14.0F) / 30.0F) * (1.0F - sm((t - 60.0F) / 20.0F));
        o.head = headClamp(hh, o.neckY);
        o.headRoll = 8.0F * Mth.sin(0.23F * t) * sm((t - 20.0F) / 20.0F);
        o.headYaw = 12.0F * Mth.sin(0.15F * t + 0.7F) * sm((t - 150.0F) / 30.0F);
        return o;
    }

    // ------------------------------------------------------------------------------------------ variation 4: broken legs, on the stomach
    private static float legs4(float t) { return k(t, 0, -90, 96, -90, 126, -50, 144, -52, 156, -90); }
    private static float torso4(float t) { return k(t, 0, -90, 40, -90, 96, -42, 126, -20, 140, -24, 156, -80, 168, -72, 190, -56); }

    private static Out brokenStomach(float t) {
        Out o = new Out();
        float la = legs4(t);
        o.hipY = hipFromLeg(la);
        float dist = RiseMath.dist(3, t);
        o.hipZ = k(t, 0, 0, 96, 0, 126, -0.15F, 156, 0) - dist;
        for (int i = 0; i < 2; i++) {   // limp: follow the hips late, drag behind
            o.leg[i] = legs4(t - 5.0F * i) + 5.0F * Mth.sin(0.2F * t + i * 2.0F) * sm((t - 90.0F) / 20.0F);
            o.legSplay[i] = (i == 0 ? 1 : -1) * 7.0F * sm((t - 90.0F) / 40.0F);
        }
        float crawl = sm((t - 160.0F) / 15.0F);
        o.torso = torso4(t) + 3.0F * Mth.sin(0.3F * (t - 160.0F)) * crawl;
        chain(o);
        float sy = o.shoulderY[0], sz = o.shoulderZ[0];
        for (int i = 0; i < 2; i++) {
            float plant = sm((t - (12.0F + 5.0F * i)) / 20.0F);
            float p = (t - 170.0F) * 0.12F + i * Mth.PI;
            float ez = Mth.lerp(crawl, -0.9F, o.hipZ - 0.95F + 0.30F * Mth.sin(p));
            float ey = 0.08F + 0.2F * Math.max(0.0F, Mth.cos(p)) * crawl;
            float ik = reach(sy, sz, ey, ez);
            o.arm[i] = Mth.lerp(plant, 80.0F, ik);
        }
        float hh = headClamp(torso4(t - 9.0F) - 62.0F * sm((t - 14.0F) / 30.0F), o.neckY);
        float uh = sm((t - 190.0F) / 30.0F);   // only moves again once the upper body is stable
        o.head = Mth.lerp(uh, hh, -35.0F + 6.0F * Mth.sin(0.3F * (t - 190.0F)) * uh);
        o.headRoll = 7.0F * Mth.sin(0.2F * t) * (1.0F - uh);
        o.headYaw = 10.0F * Mth.sin(0.16F * t) * (1.0F - uh) + 16.0F * Mth.sin(0.35F * (t - 190.0F)) * uh;
        return o;
    }

    // ------------------------------------------------------------------------------------------ variation 5: headshot fall, then a short get-up
    private static final float FALL = 22.0F, RECOVER_SPEED = 1.25F;

    private static Out mix(Out a, Out b, float w) {
        Out o = new Out();
        o.hipY = Mth.lerp(w, a.hipY, b.hipY); o.hipZ = Mth.lerp(w, a.hipZ, b.hipZ);
        o.torso = Mth.lerp(w, a.torso, b.torso); o.head = Mth.lerp(w, a.head, b.head);
        o.headYaw = Mth.lerp(w, a.headYaw, b.headYaw); o.headRoll = Mth.lerp(w, a.headRoll, b.headRoll);
        o.neckY = Mth.lerp(w, a.neckY, b.neckY); o.neckZ = Mth.lerp(w, a.neckZ, b.neckZ);
        for (int i = 0; i < 2; i++) {
            o.leg[i] = Mth.lerp(w, a.leg[i], b.leg[i]); o.arm[i] = Mth.lerp(w, a.arm[i], b.arm[i]);
            o.armSplay[i] = Mth.lerp(w, a.armSplay[i], b.armSplay[i]); o.legSplay[i] = Mth.lerp(w, a.legSplay[i], b.legSplay[i]);
            o.armRoll[i] = Mth.lerp(w, a.armRoll[i], b.armRoll[i]);
            o.shoulderY[i] = Mth.lerp(w, a.shoulderY[i], b.shoulderY[i]); o.shoulderZ[i] = Mth.lerp(w, a.shoulderZ[i], b.shoulderZ[i]);
        }
        return o;
    }

    /** Knocked off balance: falls onto its back, then gets up with the normal get-up played a little faster (the head lags: it is the normal get-up's). */
    private static Out fallRecover(float t) {
        float u = 6.0F + (t - FALL) * RECOVER_SPEED;
        if (t >= FALL + 4.0F) return normal(u);
        Out f = falling(t);
        if (t < FALL - 4.0F) return f;
        return mix(f, normal(u), sm((t - (FALL - 4.0F)) / 8.0F));
    }

    private static Out falling(float t) {
        Out o = new Out();
        float u = c01(t / 16.0F);
        float th = 90.0F * u * u - 4.0F * Mth.sin(Mth.PI * c01((t - 16.0F) / 8.0F));   // gathers speed, small bounce on the ground
        float c = Mth.cos(rad(th)), s = Mth.sin(rad(th));
        o.hipY = LEG * c + 0.125F * s;
        o.hipZ = LEG * s - LEG * (Mth.clamp(th, 0.0F, 90.0F) / 90.0F);
        for (int i = 0; i < 2; i++) o.leg[i] = th + 3.0F * Mth.sin(0.6F * t + i * 1.4F) * sm((t - 4.0F) / 6.0F);
        float lag = c01((t - 2.0F) / 16.0F);
        o.torso = 90.0F * lag * lag;
        chain(o);
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            o.arm[i] = Mth.lerp(sm((t - 6.0F) / 16.0F), 80.0F + 60.0F * sm(t / 6.0F), 90.0F);   // thrown up, then falls along the body
            o.armSplay[i] = -out * 10.0F * sm(t / 6.0F) * (1.0F - sm((t - 10.0F) / 10.0F));
        }
        float hl = c01((t - 4.0F) / 16.0F);
        o.head = headClamp(90.0F * hl * hl, o.neckY);
        o.headRoll = 8.0F * Mth.sin(0.3F * t) * sm((t - 14.0F) / 8.0F);
        return o;
    }

    // ------------------------------------------------------------------------------------------ variations 6-8: directional headshot falls
    // The zombie loses its balance and goes down onto its RIGHT side, then rolls back up with a short, simple get-up.
    //   kind 0: shot from its right  - head knocked to the left, upper body thrown off balance, one arm braces, one flails
    //   kind 1: shot from its left   - head knocked to the right, torso reacts slightly, it is pushed over at once
    //   kind 2: shot from behind     - head snaps forward and creeps back, upper body jerks forward, arms thrown forward

    /** {fall starts, fall ends, get-up starts, get-up ends, sway at the impact, sway at the start of the fall} */
    /** Tick of a headshot fall at which the body reaches the ground (for the fall sound). */
    public static int groundContact(int variant) {
        if (variant == 4) return 16;
        return Math.round(sideTimes(Math.max(0, Math.min(2, variant - 5)))[1]);
    }

    private static float[] sideTimes(int kind) {
        switch (kind) {
            case 0: return new float[]{7.0F, 24.0F, 58.0F, 114.0F, 7.0F, -7.0F};
            case 1: return new float[]{4.0F, 19.0F, 52.0F, 108.0F, -3.0F, -8.0F};
            default: return new float[]{9.0F, 26.0F, 60.0F, 116.0F, 0.0F, -4.0F};
        }
    }

    /** Body roll of the side fall: impact sway, the topple (gathers speed, small bounce), lying, then back up. */
    private static float sidePhi(float t, int kind) {
        float[] k = sideTimes(kind);
        float pre = k(t, 0, 0, 3.0F, k[4], k[0], k[5]);
        float fu = c01((t - k[0]) / (k[1] - k[0]));
        float phi = pre + (-90.0F - k[5]) * fu * fu + 4.0F * Mth.sin(Mth.PI * c01((t - k[1]) / 9.0F));
        return phi * (1.0F - sm((t - k[2]) / (k[3] - k[2])));
    }

    private static Out sideFall(float t, int kind) {
        float[] k = sideTimes(kind);
        float tf0 = k[0], tf1 = k[1], tg0 = k[2], tg1 = k[3];
        boolean back = kind == 2;
        Out o = new Out();
        float fu = c01((t - tf0) / (tf1 - tf0));
        float lying = sm((t - tf1) / 6.0F) * (1.0F - sm((t - tg0) / 10.0F));
        float up = c01((t - tg0) / (tg1 - tg0));
        o.roll = sidePhi(t, kind);

        o.hipY = LEG;
        o.hipZ = 0.0F;
        for (int i = 0; i < 2; i++) {
            float lift = (i == 1 ? -26.0F : -10.0F) * Mth.sin(Mth.PI * c01((t - tf0) / 20.0F));   // legs kick as it topples
            float curl = -18.0F * Mth.sin(Mth.PI * up);                                           // and gather for the get-up
            o.leg[i] = lift + curl + 3.0F * Mth.sin(0.6F * t + 1.4F * i) * lying;
            o.legSplay[i] = (i == 0 ? 1.0F : -1.0F) * 6.0F * fu * (1.0F - sm((t - tg0) / 20.0F));
        }
        float jerk = back ? -16.0F * (float) Math.exp(-sq((t - 3.0F) / 4.0F)) - 6.0F * fu * (1.0F - sm((t - tg0) / 12.0F))
                          : 3.0F * (float) Math.exp(-sq((t - 3.0F) / 3.0F));
        o.torso = jerk - 24.0F * Mth.sin(Mth.PI * up);   // forward over the arms when it pushes itself up
        chain(o);

        float[] peak = kind == 0 ? new float[]{118.0F, 165.0F} : kind == 1 ? new float[]{150.0F, 128.0F} : new float[]{140.0F, 150.0F};
        float flutter = sm(t / 3.0F) * (1.0F - sm((t - tf1 - 6.0F) / 10.0F));
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            float ta = t - 2.0F * i;                                                              // never in step
            o.arm[i] = k(ta, 0, 80, tf0, peak[i], tf1, 100, tg0, 100, tg0 + 18.0F, 62, tg1, 70, tg1 + 14.0F, 80)
                    + 6.0F * Mth.sin(0.9F * t + i * 2.3F) * flutter;
            o.armSplay[i] = -out * 18.0F * sm(t / 5.0F) * (1.0F - sm((t - tf1) / 14.0F)) * (kind == 0 && i == 1 ? 1.3F : 1.0F);
        }

        // head: knocked by the impact, then it trails the body (a little late) and settles once upright
        float hp = back ? k(t, 0, 0, 2.5F, -34, 14, -26, 40, -10, tg1 + 6.0F, 0) : k(t, 0, 0, 2.5F, 18, 12, 8, 30, 0);
        o.head = hp;
        float knock = kind == 2 ? 6.0F * Mth.sin(0.4F * t) * (1.0F - sm((t - 30.0F) / 20.0F))
                : (kind == 0 ? 1.0F : -1.0F) * k(t, 0, 0, 2.5F, 34, 12, 22, 30, 8, 50, 0);
        o.headRoll = knock + 0.85F * (sidePhi(t - 9.0F, kind) - sidePhi(t, kind));
        return o;
    }

    private static float sq(float v) { return v * v; }
}
