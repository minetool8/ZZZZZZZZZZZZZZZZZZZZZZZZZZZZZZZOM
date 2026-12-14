package com.example.zombieai.ai;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * A get-up that is worked out, not played back. Every zombie runs a small simulation from the way its body really lies (on its
 * back, on its stomach, turned onto its side by some angle) and a seed of its own:
 *
 * - feet and hands are PLANTED on the ground; the hips are placed from the planted feet and from the lowest point of the legs,
 *   the torso and the head, so the body always rests on something and never sinks into the floor;
 * - the arms are solved to reach the planted hands (their length limits how far the torso can lift: the push is limited by the
 *   arms, not by a timer), and the hands scoot along the floor when the shoulders move away from them;
 * - progress is not a clock: it advances with the zombie's effort and is slowed down when the centre of mass is not over its
 *   support (hands and feet), it drops back when it slips (a few random slips per zombie), and it only starts after the body
 *   has rolled flat from its side and a moment of lying stunned;
 * - everything moves toward its target with a limited speed, so nothing snaps.
 *
 * Two strategies come out of the geometry: from the back the zombie sits up with its hands behind it, then folds forward over
 * its legs, plants the hands in front, pulls the feet in and rises; from the stomach it pushes up, walks the feet in under the
 * hips and rises. The result is a list of poses (one per tick) in the rig of {@link RisePose}, cached per (strategy, roll, seed).
 */
public final class ProcPose {
    private ProcPose() {}

    private static final float LEG = RisePose.LEG, TORSO = RisePose.TORSO, SHOULDER = RisePose.SHOULDER, ARM = 0.75F;
    private static final int MAX_STEPS = 640;
    /** Number of values describing how the limbs lay (see CorpseInfo.Lying.limbs): 10 limb angles + head yaw + head roll. */
    public static final int LIMB_VALUES = 12;

    private static final Map<Long, Plan> CACHE = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Plan> eldest) { return size() > 48; }
    };

    public static final class Plan {
        public final RisePose.Out[] frames;
        Plan(RisePose.Out[] frames) { this.frames = frames; }
        public int total() { return frames.length; }
    }

    /** The whole get-up of a zombie: front = it lies on its stomach, roll = degrees it lies turned onto its side. */
    public static Plan plan(boolean front, float roll, int seed) { return plan(front, roll, seed, null, false); }

    /** The limb angles as they travel in the packet (2 degree steps): server and client must work from the same numbers. */
    public static float[] quantize(float[] limbs) {
        if (limbs == null || limbs.length < 10) return null;
        float[] q = new float[LIMB_VALUES];
        for (int i = 0; i < LIMB_VALUES; i++) {
            float v = i < limbs.length ? limbs[i] : 0.0F;   // an older 10-value set: the head is straight
            q[i] = Math.max(-254.0F, Math.min(254.0F, Math.round(v / 2.0F) * 2.0F));
        }
        return q;
    }

    /** limbs = where the torso, head, arms and legs were when the body fell (see CorpseInfo.Lying), or null for a tidy start. */
    public static Plan plan(boolean front, float roll, int seed, float[] limbs) { return plan(front, roll, seed, limbs, false); }

    /** crippled = broken legs: the legs are dead weight, the body is dragged up on the arms as far as the crawl and held there. */
    public static synchronized Plan plan(boolean front, float roll, int seed, float[] limbs, boolean crippled) {
        float r = Mth.clamp(roll, -254.0F, 254.0F);
        int lh = 0;
        if (limbs != null && limbs.length >= 10) {
            int[] q = new int[LIMB_VALUES];
            for (int i = 0; i < LIMB_VALUES; i++) q[i] = Math.round((i < limbs.length ? limbs[i] : 0.0F) / 2.0F);
            lh = java.util.Arrays.hashCode(q);
        }
        long key = (((long) seed) << 16) ^ ((long) (Math.round(r) + 256) << 2) ^ (front ? 1L : 0L) ^ (crippled ? 2L : 0L) ^ ((long) lh << 40);
        Plan p = CACHE.get(key);
        if (p == null) {
            p = simulate(front, r, seed, limbs, crippled);
            CACHE.put(key, p);
        }
        return p;
    }

    public static RisePose.Out pose(boolean front, float roll, int seed, float t) { return pose(front, roll, seed, t, null); }

    public static RisePose.Out pose(boolean front, float roll, int seed, float t, float[] limbs) { return pose(front, roll, seed, t, limbs, false); }

    public static RisePose.Out pose(boolean front, float roll, int seed, float t, float[] limbs, boolean crippled) {
        RisePose.Out[] f = plan(front, roll, seed, limbs, crippled).frames;
        float x = Mth.clamp(t, 0.0F, f.length - 1.0F);
        int i = (int) x;
        return blend(f[i], f[Math.min(f.length - 1, i + 1)], x - i);
    }

    private static RisePose.Out blend(RisePose.Out a, RisePose.Out b, float w) {
        RisePose.Out o = new RisePose.Out();
        o.hipY = Mth.lerp(w, a.hipY, b.hipY); o.hipZ = Mth.lerp(w, a.hipZ, b.hipZ);
        o.torso = Mth.lerp(w, a.torso, b.torso); o.head = Mth.lerp(w, a.head, b.head);
        o.headYaw = Mth.lerp(w, a.headYaw, b.headYaw); o.headRoll = Mth.lerp(w, a.headRoll, b.headRoll);
        o.neckY = Mth.lerp(w, a.neckY, b.neckY); o.neckZ = Mth.lerp(w, a.neckZ, b.neckZ);
        o.roll = Mth.lerp(w, a.roll, b.roll);
        for (int i = 0; i < 2; i++) {
            o.leg[i] = Mth.lerp(w, a.leg[i], b.leg[i]); o.arm[i] = Mth.lerp(w, a.arm[i], b.arm[i]);
            o.armSplay[i] = Mth.lerp(w, a.armSplay[i], b.armSplay[i]); o.legSplay[i] = Mth.lerp(w, a.legSplay[i], b.legSplay[i]);
            o.armRoll[i] = Mth.lerp(w, a.armRoll[i], b.armRoll[i]);
            o.shoulderY[i] = Mth.lerp(w, a.shoulderY[i], b.shoulderY[i]); o.shoulderZ[i] = Mth.lerp(w, a.shoulderZ[i], b.shoulderZ[i]);
        }
        return o;
    }

    // ------------------------------------------------------------------------------------------ the simulation
    private static float rad(float d) { return d * (Mth.PI / 180.0F); }
    private static float sinD(float d) { return Mth.sin(rad(d)); }
    private static float cosD(float d) { return Mth.cos(rad(d)); }
    private static float sm(float u) { return RiseMath.sm(u); }
    private static float c01(float u) { return Mth.clamp(u, 0.0F, 1.0F); }
    private static float approach(float cur, float target, float maxStep) { return cur + Mth.clamp(target - cur, -maxStep, maxStep); }

    /** The shortest way round from a to b, in degrees (-180..180). */
    private static float angDiff(float a, float b) { float d = (b - a) % 360.0F; if (d > 180.0F) d -= 360.0F; if (d < -180.0F) d += 360.0F; return d; }

    /** Moves an angle toward a target along the shortest way round (an arm sweeping over the floor turns about the shoulder, it does not go through the floor). */
    private static float approachAngle(float cur, float target, float maxStep) { return cur + Mth.clamp(angDiff(cur, target), -maxStep, maxStep); }

    private static float lerpAngle(float w, float a, float b) { return a + w * angDiff(a, b); }

    /** Angle of an arm hanging from (sy, sz) that points at (ey, ez); 0 = hanging down, positive = swung forward. */
    private static float reach(float sy, float sz, float ey, float ez) {
        return (float) Math.toDegrees(Math.atan2(-(ez - sz), -(ey - sy)));
    }

    /** Lowest the hips can be for this torso angle: the torso (a box 0.25 thick) must not go into the floor. */
    private static float torsoFloor(float th) {
        return -Math.min(0.0F, TORSO * cosD(th)) + 0.125F * Math.abs(sinD(th));
    }

    // ------------------------------------------------------------------------------------------ organic motion helpers
    /**
     * A follower with mass: it is pulled towards a target by a spring and slowed by damping, so it accelerates and decelerates
     * gradually, lags behind a moving target and (when under-damped) overshoots a little, instead of travelling at a fixed speed
     * and stopping dead. v is the speed in degrees per tick; the speed limit is the strength of the zombie, not the animation.
     */
    private static final class Spr {
        float x, v;
        Spr(float x0) { x = x0; }

        float step(float target, float omega, float zeta, float maxV) {
            v += omega * omega * (target - x) - 2.0F * zeta * omega * v;
            if (v > maxV) v = maxV; else if (v < -maxV) v = -maxV;
            x += v;
            return x;
        }

        /** The same along the shortest way round (an arm sweeping over the floor turns about its shoulder). */
        float stepAngle(float target, float omega, float zeta, float maxV) {
            return step(x + angDiff(x, target), omega, zeta, maxV);
        }
    }

    /** Smooth, never-repeating-looking wobble per channel (three unrelated slow sines), so no two limbs move in step. */
    private static final class Noise {
        static final int NCH = 14;   // 0 torso lean, 1 body roll, 2 effort, 3/4 head yaw/roll, 5 head pitch, 6/7 arm swing, 8/9 arm splay, 10/11 leg splay, 12/13 leg swing
        final float[][] f = new float[NCH][3], p = new float[NCH][3];

        Noise(Random r) {
            for (int c = 0; c < NCH; c++) {
                f[c][0] = 0.07F + 0.08F * r.nextFloat();
                f[c][1] = 0.15F + 0.12F * r.nextFloat();
                f[c][2] = 0.31F + 0.20F * r.nextFloat();
                for (int k = 0; k < 3; k++) p[c][k] = r.nextFloat() * 6.2831853F;
            }
        }

        float at(int ch, float t) {
            return 0.55F * Mth.sin(f[ch][0] * t + p[ch][0]) + 0.30F * Mth.sin(f[ch][1] * t + p[ch][1]) + 0.15F * Mth.sin(f[ch][2] * t + p[ch][2]);
        }
    }

    private static Plan simulate(boolean front, float roll0, int seed, float[] limbs, boolean crippled) {
        Random rng = new Random(seed * 0x9E3779B97F4A7C15L ^ (front ? 0x51ED27L : 0x2B7A3L));
        // which limbs are broken (the top 4 bits of the seed): arms 0 right, 1 left; legs 0 right, 1 left. They decide what the body can do.
        final int mask = (seed >>> 28) & 15;
        final boolean[] armBr = {(mask & 1) != 0, (mask & 2) != 0}, legBr = {(mask & 4) != 0, (mask & 8) != 0};
        final int nArmBr = (armBr[0] ? 1 : 0) + (armBr[1] ? 1 : 0), nLegBr = (legBr[0] ? 1 : 0) + (legBr[1] ? 1 : 0), nWork = 2 - nArmBr;
        final int workArm = !armBr[0] ? 0 : !armBr[1] ? 1 : -1;
        final float tempo0 = 0.75F + rng.nextFloat() * 0.55F;                // how strong this zombie is
        // how it was hit / came down (bits 23-27 of the seed, see FakeDeath.CTX_*)
        final int ctx = (seed >>> 23) & 31;
        final boolean dazed = (ctx & 1) != 0, winded = (ctx & 2) != 0, hurried = (ctx & 4) != 0;
        final float tempo = tempo0 * Math.max(0.45F, 1.0F - 0.2F * nArmBr - 0.15F * nLegBr) * (dazed ? 0.9F : 1.0F) * (winded ? 0.88F : 1.0F) * (hurried ? 1.25F : 1.0F);   // a hurt body is slower
        final int delay0 = 6 + rng.nextInt(18);                               // it lies stunned for a moment first
        final int delay = hurried ? Math.max(3, delay0 - 5) : delay0 + (dazed ? 22 + (int) (Math.abs(seed % 31)) : 0) + (winded ? 8 : 0);   // dazed: it takes a while to come round
        final float cobra = 14.0F + rng.nextFloat() * 16.0F;                  // how upright the torso gets on straight arms, hips on the floor
        final float fold = -(122.0F + rng.nextFloat() * 28.0F);               // how far it folds over its legs with the hips up
        final float zfEnd = 0.02F + rng.nextFloat() * 0.22F;                  // how close the feet come to the hands
        final float lean = (rng.nextFloat() - 0.5F) * 10.0F;
        final float sway = 0.6F + rng.nextFloat() * 0.8F;
        final float phase = rng.nextFloat() * 6.0F;
        final int nSlip = rng.nextInt(3) + (mask != 0 ? 1 : 0);              // it may lose its grip and drop back (more often when hurt)
        float[] slipAt = new float[nSlip];
        boolean[] slipDone = new boolean[nSlip];
        for (int k = 0; k < nSlip; k++) slipAt[k] = 0.2F + rng.nextFloat() * 0.5F;

        final float th0 = front ? -90.0F : 90.0F;
        // Where every limb is when the zombie wakes: as the ragdoll left it (any odd position), or tidy when that is not known.
        final boolean has = limbs != null && limbs.length >= 10;
        final boolean hasHead = has && limbs.length >= 12;
        float thF = has ? limbs[0] : th0, headF = has ? limbs[1] : th0, phi = roll0;
        float[] armF = {has ? limbs[2] : 0.0F, has ? limbs[3] : 0.0F};
        float[] spF = {has ? limbs[4] : 0.0F, has ? limbs[5] : 0.0F};
        float[] alL = {has ? limbs[6] : th0, has ? limbs[7] : th0};
        float[] lsF = {has ? limbs[8] : 7.0F, has ? limbs[9] : -7.0F};
        float alF = (alL[0] + alL[1]) * 0.5F;
        float err = 0.0F;
        // What is drawn is a state of its own that follows the target (the first frame is the ragdoll as it is).
        float[] armD = {armF[0], armF[1]}, rollF = {0.0F, 0.0F};
        float headD = headF;
        // The limbs do not all start to move at once: each one begins after a moment of its own, and moves at an uneven pace.
        // One limb at a time: first one arm feels for the floor, then the weight shifts, the other arm follows much later, then the
        // legs one after the other, the head last. Which arm / leg leads is different for every zombie (a trapped arm is freed later).
        final int leadR = rng.nextInt(2), legLead = rng.nextInt(2);
        final int lead = (ctx & 8) != 0 ? 1 : (ctx & 16) != 0 ? 0 : leadR;   // the arm on the side that was not hit moves first
        final int[] armDelay = new int[2], legDelay = new int[2];
        armDelay[lead] = 2 + rng.nextInt(8);
        armDelay[1 - lead] = armDelay[lead] + (hurried ? 12 : 24) + rng.nextInt(22);
        legDelay[legLead] = armDelay[1 - lead] + 12 + rng.nextInt(14);
        legDelay[1 - legLead] = legDelay[legLead] + 14 + rng.nextInt(16);
        final int headDelay = armDelay[lead] + 6 + rng.nextInt(10);
        // the second leg / arm also follows the plan a while later than the first (the weight is on the first one)
        final int[] legLag = new int[2], armLag = new int[2];
        legLag[1 - legLead] = 12 + rng.nextInt(14);
        armLag[1 - lead] = 8 + rng.nextInt(10);
        final float[] alpH = new float[MAX_STEPS + 16];
        final float[][] tgtH = new float[2][MAX_STEPS + 16];
        // How heavy this body is (every spring is slower for a heavy one), its own wobble, how hard it has to rest, how far it can reach.
        final float heavy = 0.85F + rng.nextFloat() * 0.30F;
        final Noise nz = new Noise(rng);
        final int nRest = hurried ? 0 : rng.nextInt(3) + (mask != 0 ? 1 + nArmBr : 0) + (dazed ? 1 : 0) + (winded ? 1 : 0);   // and has to rest more
        final float[] restAt = new float[nRest];
        final boolean[] restDone = new boolean[nRest];
        for (int k = 0; k < nRest; k++) restAt[k] = 0.12F + rng.nextFloat() * 0.65F;
        final float reachK = ARM * (0.92F + 0.06F * rng.nextFloat()) + 0.09F;
        // While it lies there it is not dead still: it twitches, an arm, a leg, the head, now and then (more when it is dazed).
        final int nStir = 2 + rng.nextInt(3) + (dazed ? 2 : 0);
        final float[] stirT = new float[nStir], stirA = new float[nStir];
        final int[] stirW = new int[nStir];   // which limb: 0 arm R, 1 arm L, 2 leg R, 3 leg L, 4 head, 5 torso
        for (int k = 0; k < nStir; k++) {
            stirT[k] = 5.0F + rng.nextFloat() * Math.max(10.0F, delay + 10);
            stirA[k] = (rng.nextBoolean() ? 1.0F : -1.0F) * (3.0F + 6.0F * rng.nextFloat()) * (dazed ? 1.5F : 1.0F);
            stirW[k] = rng.nextInt(6);
        }
        // Its manner (all from the seed, so every zombie has its own): how creepy it moves.
        final float creep = rng.nextFloat();
        final int nFreeze = creep > 0.35F ? 1 + rng.nextInt(3) : rng.nextInt(2);        // it stops dead in the middle of the effort, then lurches on
        final float[] freezeAt = new float[nFreeze];
        final int[] freezeLen = new int[nFreeze];
        final boolean[] freezeDone = new boolean[nFreeze];
        for (int k = 0; k < nFreeze; k++) { freezeAt[k] = 0.12F + rng.nextFloat() * 0.72F; freezeLen[k] = 3 + rng.nextInt(5); }
        final float cock = (rng.nextFloat() - 0.5F) * 2.0F * (5.0F + 11.0F * creep);    // the head sits cocked to one side
        final float spider = creep > 0.7F ? 7.0F + 9.0F * rng.nextFloat() : 0.0F;       // the arms splay out wide, like a spider's
        int freeze = 0, burst = 0;   // the shoulders never get quite as high as locked straight arms allow

        // the springs that carry the body; their first value is the ragdoll as it lay
        final Spr thS = new Spr(thF), headS = new Spr(headF);
        final Spr headYawS = new Spr(hasHead ? limbs[10] : 0.0F), headRollS = new Spr(hasHead ? limbs[11] : 0.0F);
        final Spr[] armS = {new Spr(armF[0]), new Spr(armF[1])}, spS = {new Spr(spF[0]), new Spr(spF[1])};
        final Spr headDS = new Spr(headF);
        final Spr[] armDS = {new Spr(armF[0]), new Spr(armF[1])};
        final Spr[] legS = {new Spr(alL[0]), new Spr(alL[1])}, lsS = {new Spr(lsF[0]), new Spr(lsF[1])}, rollS = {new Spr(0.0F), new Spr(0.0F)};
        final float sgn = th0 > 0.0F ? 1.0F : -1.0F;

        final float sMax = crippled ? 0.30F : 1.0F;   // broken legs: only as far as the crawl
        float s = 0.0F, slip = 0.0F, rest = 0.0F, margin = 1.0F, wF = 1.0F, load = 0.0F, instab = 0.0F;
        boolean handsOn = true;
        float hyPrev = 0.125F;
        int standT = 0, calm = 0;
        float prevS = 0.0F;   // (kept for tracing)
        boolean[] phaseHit = new boolean[3];
        final float[] phaseAt = {0.26F, 0.46F, 0.70F};
        float[] hist = new float[MAX_STEPS + 16];
        ArrayList<RisePose.Out> frames = new ArrayList<>();

        for (int t = 0; t < MAX_STEPS; t++) {
            final boolean first = has && t == 0;                                // frame 0 is the ragdoll exactly as it lay
            final float ramp = sm(t / 24.0F);                                   // small movements fade in, none starts with a jump

            // 1. roll flat from the side, after the first moment of lying still (it speeds up, and slows down as it comes flat)
            boolean rolling = Math.abs(phi) > 3.0F;
            if (t >= delay / 2 && Math.abs(phi) > 0.01F) {
                float spd = Math.min(0.7F + 2.3F * sm(Math.abs(phi) / 25.0F), 0.12F * Math.abs(phi) + 0.04F) * sm((t - delay / 2 + 1) / 9.0F);
                phi -= Math.signum(phi) * Math.min(Math.abs(phi), spd);
            }

            // 2. what the strategy wants for the progress s. Straight legs and short arms cannot push the body up on the arms alone:
            //    from the stomach it pushes up into a plank, walks the feet in, and folds over at the hips with the hands on the
            //    floor (hips high); from the back it sits up, reaches forward over the legs and lifts the hips the same way.
            //    From the fold it unrolls the spine and stands.
            float a, b, f, d, thP, alP, zf;
            boolean handsBehind;
            if (front) {
                a = sm(s / 0.26F); b = sm((s - 0.22F) / 0.42F); f = 0.0F; d = sm((s - 0.72F) / 0.28F);
                thP = (-90.0F + (90.0F - cobra) * a + (fold + cobra) * b) * (1.0F - d);
                alP = (-90.0F + 78.0F * b) * (1.0F - d);
                zf = (0.75F + (zfEnd - 0.75F) * b) * (1.0F - d);
                handsBehind = s < 0.34F;                                         // on the cobra the hands are beside the ribs, behind the shoulders
            } else {
                a = sm(s / 0.28F); f = sm((s - 0.28F) / 0.18F); b = sm((s - 0.42F) / 0.34F); d = sm((s - 0.78F) / 0.22F);
                thP = (90.0F - 78.0F * a - 82.0F * f + (fold + 70.0F) * b) * (1.0F - d);
                alP = (90.0F - 82.0F * b) * (1.0F - d);
                zf = (-0.75F + (0.75F + zfEnd) * b) * (1.0F - d);
                handsBehind = s < 0.30F;                                         // sitting up: it props itself on its hands behind it
            }
            // the weight shifts: the torso drifts a little about the plan, more when the body is not well supported
            thP += lean * Mth.sin(Mth.PI * c01((s - 0.3F) / 0.5F)) * 0.5F * (1.0F - d);
            thP += 2.4F * nz.at(0, t) * (0.35F + 0.65F * instab) * ramp * (1.0F - d) * c01(s / 0.2F);

            if (crippled) { alP = th0; zf = 0.75F; }   // broken legs push nothing: they trail behind the body
            if (winded) {   // it has had the wind knocked out of it: it gets up hunched over and breathes hard on the way
                thP -= 12.0F * Mth.sin(Mth.PI * c01((s - 0.55F) / 0.45F)) * (1.0F - d);
                thP += 1.5F * Mth.sin(0.35F * t) * c01((s - 0.4F) / 0.3F) * (1.0F - d);
            }
            float wS = 1.0F - sm((s - (front ? 0.68F : 0.74F)) / 0.14F);

            // 3. legs: each is brought to where it can push at its own pace and with its own mass, the feet are planted at zf,
            //    the hips follow from them
            err = 0.0F;
            alpH[t] = alP;
            for (int i = 0; i < 2; i++) {
                float alPi = alpH[Math.max(0, t - legLag[i])];
                float pace = 0.7F + 0.3F * Mth.sin(0.4F * t + i * 1.9F + phase);
                if (!first && t >= legDelay[i]) {
                    float jit = 2.0F * nz.at(12 + i, t) * ramp * (1.0F - d);
                    float tgtLeg = alPi + jit;
                    if (crippled && nLegBr == 1 && !legBr[i]) tgtLeg += 16.0F * Mth.sin(0.16F * t + phase) * c01(s / 0.08F);   // the sound leg helps with small pushes
                    if (!crippled && legBr[i]) {
                        // a broken leg takes no weight: it trails behind, as low as the floor lets it (the foot must not go into it)
                        float sg2 = Math.signum(Math.abs(alP) > 0.5F ? alP : th0);
                        float minA = hyPrev < LEG ? (float) Math.toDegrees(Math.acos(Mth.clamp(hyPrev / LEG, 0.0F, 1.0F))) : 0.0F;
                        tgtLeg = sg2 * Math.max(minA, Mth.lerp(c01(d), 35.0F, 10.0F));
                    }
                    alL[i] = legS[i].step(tgtLeg, (legBr[i] ? 0.08F : 0.15F) * pace / heavy, legBr[i] ? 1.2F : 1.0F, 3.8F * pace * 1.25F);
                }
                err = Math.max(err, Math.abs(alL[i] - alPi));
            }
            alF = (alL[0] + alL[1]) * 0.5F;
            float hy0 = LEG * cosD(alL[0]) + 0.125F * Math.abs(sinD(alL[0]));
            float hy1 = LEG * cosD(alL[1]) + 0.125F * Math.abs(sinD(alL[1]));
            int sup = hy0 >= hy1 ? 0 : 1;                                       // the leg that is on the floor carries the hips
            if (legBr[0] != legBr[1]) sup = legBr[0] ? 1 : 0;                   // never the broken one
            float hz = zf + LEG * sinD(alL[sup]);
            float hy = Math.max(hy0, hy1);

            // 4. torso: as close to the plan as the body allows. It must not go into the floor (with the feet planted the
            //    hips are where the legs put them), and while the hands are on the floor the shoulders must be within the
            //    reach of the arms, so a high hip folds the torso down over the legs by itself.
            float cand = thS.x + Mth.clamp(thP - thS.x, -40.0F, 40.0F);   // look for a feasible torso angle near where it is, not on the far side of the floor
            // From the stomach the hands leave the floor as soon as the shoulders are higher than the arms can reach, for good.
            wF = approach(wF, handsOn ? wS : 0.0F, 0.1F);
            float w = nWork > 0 ? wF : 0.0F;   // with no working arm nothing is pushed on, the shoulders are not held by hands
            float best = Float.NaN, bestAny = Float.NaN;
            float bestD = Float.MAX_VALUE, bestAnyD = Float.MAX_VALUE;
            for (int th = 90; th >= -178; th--) {
                if (torsoFloor(th) > hy + 0.012F) continue;                        // would lie inside the floor
                float dd = Math.abs(th - cand);
                if (dd < bestAnyD) { bestAnyD = dd; bestAny = th; }
                if (w > 0.4F && hy + SHOULDER * cosD(th) > reachK) continue;       // the hands could not reach the floor
                if (dd < bestD) { bestD = dd; best = th; }
            }
            float lim = !Float.isNaN(best) ? best : (!Float.isNaN(bestAny) ? bestAny : th0);
            if (!first) {
                // heavy: it speeds up slowly, and once it is nearly upright it rocks (under-damped) instead of stopping dead
                float om = 0.17F / heavy * (1.0F - 0.25F * c01(load));
                thF = thS.step(lim, om, Mth.lerp(c01(d), 1.0F, 0.55F), 3.5F);
            }
            err = Math.max(err, Math.abs(thF - lim) * 0.5F);   // against what the body can do, not what the plan wishes (the floor and the arms limit it)
            hy = Math.max(hy, torsoFloor(thF));

            // twitches while it lies there (they die away as it starts to move)
            float[] stir = new float[6];
            float lying = 1.0F - c01(s / 0.06F);
            if (lying > 0.0F) {
                for (int k = 0; k < nStir; k++) {
                    if (t < stirT[k]) continue;
                    float u = t - stirT[k];
                    stir[stirW[k]] += stirA[k] * (float) Math.exp(-u / 5.0F) * Mth.sin(0.85F * u) * lying;
                }
            }
            RisePose.Out o = new RisePose.Out();
            o.hipY = hy;
            o.hipZ = hz;
            o.torso = thF + stir[5] * 0.3F;
            o.roll = phi;
            RisePose.chain(o);
            hist[t] = thF;
            hyPrev = hy;

            // 5. arms: planted hands reach down to the floor (their length decides where they land), free arms swing.
            //    Every arm is moved from where it lay to where it can push, at its own pace, across the floor; nothing is set directly.
            float szAvg = (o.shoulderZ[0] + o.shoulderZ[1]) * 0.5F;
            float handZ = szAvg;
            float ld = 0.0F;
            for (int i = 0; i < 2; i++) {
                float side = i == 0 ? 1.0F : -1.0F;
                float pace = 0.7F + 0.3F * Mth.sin(0.45F * t + i * 2.3F + phase);
                float down = c01Signed((o.shoulderY[i] - 0.13F) / ARM);   // the hand rests on the floor: its centre 0.13 up (the arm is 0.25 thick)
                float mag = (float) Math.toDegrees(Math.acos(down));
                float planted = mag;                                          // the swing is always 0..180; behind the shoulders = turned half a circle
                float free = 80.0F + 7.0F * sway * Mth.sin(0.33F * t + i * 2.1F + phase) * (1.0F - d) * ramp
                        + 4.0F * nz.at(6 + i, t) * ramp * (1.0F - d);
                tgtH[i][t] = armBr[i] ? planted : Mth.lerp(w, free, planted);   // a broken arm only lies / hangs where it falls
                float target = tgtH[i][Math.max(0, t - armLag[i])];
                float off = (5.0F + 4.0F * Mth.sin(0.2F * t + phase + i) + spider * w) * (1.0F - d);   // a few degrees OUT from the body, never in
                float spFree = -side * off;                                  // an arm that points forward turns outward with a negative splay for the right one
                float spT = armBr[i] ? spFree : lerpAngle(w, spFree, handsBehind ? 180.0F + side * off : spFree);   // pointing backward the sign is the other way round
                if (t == 0 && !has) {   // a tidy start: the arms lie on the floor beside the body, not in it
                    armF[i] = target; spF[i] = spT; armS[i].x = target; spS[i].x = spT;
                    armD[i] = armAboveFloor(target, o.shoulderY[i], target); armDS[i].x = armD[i];
                }
                if (!first && t >= armDelay[i]) {
                    float om = (armBr[i] ? 0.08F : 0.13F) * pace / heavy;
                    float zeta = armBr[i] ? 1.2F : 0.55F + 0.45F * w;                           // a free arm is loose and swings on a little, a planted one does not bounce
                    armF[i] = armS[i].step(target, om, zeta, 4.0F * pace * 1.3F);
                    spF[i] = spS[i].stepAngle(spT, om * 0.9F, 1.0F, 6.0F * pace * 1.3F);
                }
                err = Math.max(err, Math.abs(armF[i] - target) * 0.6F);
                err = Math.max(err, Math.abs(angDiff(spF[i], spT)) * 0.5F);
                // an arm lying under the body rests on the floor, not in it; the drawn arm gets there at a limited speed
                armD[i] = first ? armF[i] : armDS[i].step(armAboveFloor(armF[i], o.shoulderY[i], armD[i]), 0.4F, 1.0F, 10.0F);
                // the loaded arms tremble a little with the effort
                float tremble = armBr[i] ? 0.0F : 0.9F * Mth.sin(0.7F * t + i * 2.6F + phase) * c01(load) * w * ramp;
                o.arm[i] = armD[i] + tremble + stir[i];
                o.armSplay[i] = spF[i] + 2.5F * nz.at(8 + i, t) * ramp * (1.0F - d);
                // an arm that would go through the torso or a leg is turned out of the way, a few degrees per tick
                float rollNat = side * 3.0F * Mth.sin(0.27F * t + i * 1.7F) * (1.0F - d) * ramp;
                if (!first) rollF[i] = rollS[i].step(freeRoll(o, i, rollNat), 0.25F, 1.0F, 4.0F);
                o.armRoll[i] = rollF[i];
                o.leg[i] = alL[i] + side * 1.8F * Mth.sin(0.21F * t + phase) * (1.0F - d) * ramp + stir[2 + i];
                float lsT = side * (7.0F + 4.0F * Mth.sin(0.15F * t + phase)) * (1.0F - c01((s - 0.45F) / 0.4F));
                for (int it = 0; it < 20 && side * footX(o, i, lsT) < 0.02F; it++) {      // the legs must not cross: the target is kept apart
                    lsT += side * footX(o, i, lsT + 3.0F) >= side * footX(o, i, lsT - 3.0F) ? 3.0F : -3.0F;
                }
                if (!first) lsF[i] = lsS[i].step(lsT + 1.5F * nz.at(10 + i, t) * ramp, 0.13F / heavy, 1.0F, 4.0F);
                o.legSplay[i] = lsF[i];
                if (i == (workArm >= 0 ? workArm : 0)) handZ = o.shoulderZ[i] - ARM * sinD(o.arm[i]) * cosD(o.armSplay[i]);
                if (!armBr[i]) ld += w * c01((o.shoulderY[i] - 0.3F) / 0.5F) * (nWork == 1 ? 1.0F : 0.5F);   // one arm alone carries all the load
            }
            load = ld;
            if (first) {
                // an arm that lies trapped under the body is freed later, and after the other one
                for (int i = 0; i < 2; i++) {
                    if (armInBody(o, i, 0.0F)) armDelay[i] += 10 + rng.nextInt(14);   // trapped under the body: it can only be freed once the weight has shifted
                }
            }

            // 6. head: follows the torso a few ticks late and hangs, never into the floor (it gets there at a limited speed).
            //    It is loose on the neck: it lags (under-damped spring), lolls, and turns to look about.
            float lagged = hist[Math.max(0, t - 7)];
            float droop = (front ? -1.0F : 1.0F) * 26.0F * (1.0F - sm((s - 0.5F) / 0.35F));
            float headT = Mth.lerp(c01(d), RisePose.headClamp(lagged + droop, o.neckY), 0.0F);
            headT += 3.0F * nz.at(5, t) * ramp * (1.0F - d);
            if (t == 0 && !has) { headF = headT; headD = headT; headS.x = headT; headDS.x = headT; }
            if (!first && t >= headDelay) headF = headS.step(headT, 0.12F / heavy, 0.5F, 6.0F);
            headD = first ? headF : headDS.step(RisePose.headClamp(headF, o.neckY), 0.35F, 1.0F, 8.0F);
            o.head = headD + stir[4];
            float yawT = (7.0F * nz.at(3, t) + 4.0F * Mth.sin(0.19F * t + phase)) * (1.0F - d) * ramp * (dazed ? 1.8F : 1.0F);
            float rollT = (5.0F * nz.at(4, t) + 2.5F * Mth.sin(0.23F * t + phase * 0.7F)) * (1.0F - d) * ramp * (dazed ? 1.8F : 1.0F) + cock * ramp * (1.0F - c01((s - 0.75F) / 0.25F));
            if (!first) {
                o.headYaw = headYawS.stepAngle(yawT, 0.09F / heavy, 0.8F, 5.0F);
                o.headRoll = headRollS.stepAngle(rollT, 0.09F / heavy, 0.8F, 5.0F);
            } else {
                o.headYaw = headYawS.x;
                o.headRoll = headRollS.x;
            }
            // the whole body shifts its weight from side to side when it is up on its hands and feet
            float shift = hy > 0.28F ? 2.0F * nz.at(1, t) * (0.4F + 0.6F * instab) * (1.0F - d) * ramp : 0.0F;
            o.roll = phi + shift;
            frames.add(o);

            // 7. balance: is the centre of mass over the support (the feet, and the hands while they are on the floor)?
            float zc = 0.4F * (hz + 0.375F * sinD(thF)) + 0.3F * (hz - 0.375F * sinD(alF))
                    + 0.1F * (o.neckZ + 0.25F * sinD(o.head)) + 0.2F * (szAvg - 0.375F * sinD(o.arm[0]) * cosD(o.armSplay[0]));
            if (hy < 0.28F) {
                margin = 1.0F;                                                  // lying on the floor: fully supported
            } else {
                float lo = zf, hi = zf;
                if (w > 0.5F && nWork > 0) { lo = Math.min(lo, handZ); hi = Math.max(hi, handZ); }
                margin = Math.min(zc - (lo - 0.30F), (hi + 0.30F) - zc);
            }
            instab = approach(instab, c01(1.0F - margin / 0.2F), 0.08F);

            // 8. effort: progress advances unless it is rolling / stunned, slows when unbalanced, strains and rests, and drops back when it slips
            float gate = Mth.clamp(0.6F + 0.4F * c01(margin / 0.12F), 0.6F, 1.0F);
            boolean settling = err > 14.0F && t < delay + 260;                   // first it sorts its limbs out, then it starts to get up
            float effort = 1.0F + 0.28F * nz.at(2, t);                           // it does not push at a constant rate
            float strain = c01((load - 0.5F) * 2.0F) * 0.25F;                    // the loaded arms are tiring
            float rate = (!rolling && !settling && t >= delay) ? tempo * 0.0108F * gate * effort * (1.0F - strain) : 0.0F;
            if (t > MAX_STEPS - 160 && s < 1.0F) rate = Math.max(rate, 0.011F);  // it always gets up in the end
            for (int k = 0; k < nSlip; k++) {
                if (!slipDone[k] && s >= slipAt[k]) { slipDone[k] = true; slip = 16.0F; thS.v += sgn * 4.0F; armS[0].v += 5.0F; armS[1].v -= 4.0F; }   // the grip is lost: the body jerks
            }
            for (int k = 0; k < nRest; k++) {
                if (!restDone[k] && s >= restAt[k]) { restDone[k] = true; rest = 10.0F + 6.0F * rng.nextFloat(); }
            }
            if (slip > 0.0F) { s -= 0.0055F; slip -= 1.0F; rate *= 0.3F; }
            if (rest > 0.0F) { rest -= 1.0F; rate *= 0.15F; }
            for (int k = 0; k < nFreeze; k++) {
                if (!freezeDone[k] && s >= freezeAt[k]) { freezeDone[k] = true; freeze = freezeLen[k]; burst = 6; }
            }
            if (freeze > 0) { freeze--; rate = 0.0F; }                                     // stopped dead
            else if (burst > 0) { burst--; rate *= 2.3F; }                                 // and then it lurches on
            prevS = s;
            s = Math.min(c01(s + rate), sMax);
            // the body answers every new effort: when the arms take the weight at a new stage the torso is pressed, and it rebounds
            for (int k = 0; k < 3; k++) {
                if (!phaseHit[k] && s >= phaseAt[k]) { phaseHit[k] = true; thS.v -= sgn * (0.9F + 0.5F * tempo); headS.v += sgn * 1.5F; }
            }

            // 9. standing: it has to find its balance before it is still (the springs are under-damped now, the arms and head swing on)
            if (crippled) {
                if (s >= sMax - 0.002F) {
                    standT++;
                    if (standT > 26 && Math.abs(thS.v) < 0.2F && Math.abs(armS[0].v) < 0.4F && Math.abs(armS[1].v) < 0.4F && Math.abs(phi) < 0.1F) break;
                }
            } else if (s >= 1.0F) {
                if (standT == 0) { float lu = 0.7F + 1.1F * creep; thS.v += 1.8F * lu; armS[0].v += 3.0F * lu; armS[1].v += 2.2F * lu; headS.v -= 1.2F * lu; }
                standT++;
                boolean still = Math.abs(thS.x) < 0.8F && Math.abs(thS.v) < 0.2F && Math.abs(alF) < 0.8F && Math.abs(phi) < 0.1F
                        && Math.abs(armS[0].v) < 0.4F && Math.abs(armS[1].v) < 0.4F && Math.abs(headS.v) < 0.35F;
                calm = still ? calm + 1 : 0;
                if (standT > 10 && calm > 5) break;
            }
        }
        return new Plan(frames.toArray(new RisePose.Out[0]));
    }

    // ------------------------------------------------------------------------------------------ the body does not go into itself
    /** Is a point of arm i inside the torso or one of the legs? (the boxes of the body: torso 0.5 x 0.25, legs 0.25 x 0.25, arm 0.25 thick) */
    public static boolean armInBody(RisePose.Out o, int i, float roll) {
        float side = i == 0 ? 1.0F : -1.0F;
        float x0 = side * 0.375F;                       // the middle of the arm
        float be = rad(o.arm[i]), r = rad(roll), sp = rad(o.armSplay[i]);
        float x1 = Mth.cos(be) * Mth.sin(r), y1 = -Mth.cos(be) * Mth.cos(r), z1 = -Mth.sin(be);
        float dx = x1 * Mth.cos(sp) + z1 * Mth.sin(sp), dy = y1, dz = -x1 * Mth.sin(sp) + z1 * Mth.cos(sp);
        float tc = cosD(o.torso), ts = sinD(o.torso);
        for (float u = 0.25F; u <= 1.001F; u += 0.15F) {
            float px = x0 + dx * ARM * u, py = o.shoulderY[i] + dy * ARM * u, pz = o.shoulderZ[i] + dz * ARM * u;
            float ry = py - o.hipY, rz = pz - o.hipZ;
            float along = ry * tc + rz * ts, perp = -ry * ts + rz * tc;
            if (along > 0.02F && along < TORSO - 0.02F && Math.abs(perp) < 0.23F && Math.abs(px) < 0.355F) return true;
            for (int k = 0; k < 2; k++) {
                float lx = k == 0 ? 0.119F : -0.119F, lc = cosD(o.leg[k]), ls = sinD(o.leg[k]);
                float la = -(ry * lc + rz * ls), lp = ry * ls - rz * lc;
                if (la > 0.02F && la < LEG - 0.02F && Math.abs(lp) < 0.23F && Math.abs(px - lx) < 0.23F) return true;
            }
        }
        return false;
    }

    private static float footX(RisePose.Out o, int k, float splay) {
        float lx = k == 0 ? 0.119F : -0.119F, be = rad(o.leg[k]), sp = rad(splay);
        return lx - LEG * Mth.sin(be) * Mth.sin(sp);
    }

    /** An arm that points down into the floor is lifted until it rests on the floor beside the body (swing 0..180, so it never flips sides). */
    private static float armAboveFloor(float beta, float sy, float prev) {
        float b = Math.max(0.0F, beta);
        while (b < 90.0F && sy - ARM * cosD(b) - 0.125F * sinD(b) < 0.0F) b += 1.0F;
        return b;
    }

    /** The roll an arm needs so that it is not inside the torso or a legs: its natural roll when that is clear, else the nearest clear one. */
    private static float freeRoll(RisePose.Out o, int i, float nat) {
        if (!armInBody(o, i, nat)) return nat;
        float outward = i == 0 ? 1.0F : -1.0F;
        for (int k = 1; k <= 20; k++) {
            float out = nat + outward * 4.0F * k, in = nat - outward * 4.0F * k;
            if (!armInBody(o, i, out)) return out;
            if (!armInBody(o, i, in)) return in;
        }
        return nat;
    }

    private static float c01Signed(float u) { return Mth.clamp(u, -1.0F, 1.0F); }
}
