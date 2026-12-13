package com.example.zombieai.client;

import com.example.zombieai.ai.RisePose;
import com.example.zombieai.net.HitReactPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Standing zombie reactions drawn part by part (through {@link RiseRender}'s part stand-ins): the scream and the
 * headshot stagger. The legs stay planted and the torso stays upright; the arms and the head do the moving. The pose is
 * blended with the model's own live pose at the start and the end, so there is never a snap.
 */
public final class ReactClient {
    private ReactClient() {}

    public static final int STAGGER_TICKS = 46;

    private static final class State { int kind; long start; float a, b, c, h, lat, force; }
    private static final Map<Integer, State> MAP = new HashMap<>();

    public static final class Result {
        public RisePose.Out out;
        public float weight;
    }

    public static void accept(HitReactPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        State s = new State();
        s.kind = p.kind;
        s.start = mc.level.getGameTime();
        s.a = p.pitchBack; s.b = p.rollRight; s.c = p.twistBack; s.h = p.h; s.lat = p.lateral; s.force = p.force;
        if (MAP.size() > 128) MAP.clear();
        MAP.put(p.entityId, s);
    }

    private static float sm(float u) { return RisePose.sm(u); }
    private static float c01(float u) { return RisePose.c01(u); }
    private static float bump(float t, float c, float w) { float d = (t - c) / w; return (float) Math.exp(-d * d); }

    /** True while a scream / stagger pose of this entity is playing. */
    public static boolean active(LivingEntity e) {
        if (MAP.isEmpty()) return false;
        State s = MAP.get(e.getId());
        if (s == null || e.isBaby() || e.isDeadOrDying()) return false;
        float dur = s.kind == HitReactPacket.KIND_SCREAM ? Math.max(Math.max(1.0F, s.a) + 2.0F, s.b) : STAGGER_TICKS;
        return e.level().getGameTime() - s.start < dur;
    }

    /** The running reaction of this entity, or null. */
    public static Result pose(LivingEntity e, float pt) {
        State s = MAP.get(e.getId());
        if (s == null) return null;
        if (e.isBaby() || e.isDeadOrDying()) { MAP.remove(e.getId()); return null; }
        float t = Math.max(0.0F, (e.level().getGameTime() - s.start) + pt);
        Result r = new Result();
        if (s.kind == HitReactPacket.KIND_SCREAM) {
            float pre = Math.max(1.0F, s.a), total = Math.max(pre + 2.0F, s.b), post = Math.max(1.0F, s.c);
            if (t >= total) { MAP.remove(e.getId()); return null; }
            r.out = scream(t, pre, total, post);
            r.weight = sm(t / 6.0F) * (1.0F - sm((t - (total - 8.0F)) / 8.0F));
        } else if (s.kind == HitReactPacket.KIND_STAGGER) {
            if (t >= STAGGER_TICKS) { MAP.remove(e.getId()); return null; }
            r.out = staggerPhysics(t, s, e.getId());
            r.weight = sm(t / 2.5F) * (1.0F - sm((t - (STAGGER_TICKS - 8.0F)) / 8.0F));
        } else {
            return null;
        }
        return r;
    }

    /** Upright stance: legs planted, arms out in front like a normal zombie. */
    private static RisePose.Out base() {
        RisePose.Out o = new RisePose.Out();
        o.hipY = RisePose.LEG;
        o.hipZ = 0.0F;
        o.torso = 0.0F;
        o.arm[0] = o.arm[1] = 80.0F;
        return o;
    }

    // ------------------------------------------------------------------------------------------ scream
    private static RisePose.Out scream(float t, float pre, float total, float post) {
        float L = Math.max(1.0F, total - pre - post);
        float Lm = Math.max(L, 60.0F);
        float s1 = pre + 0.34F * Lm, s2 = pre + 0.72F * Lm, r2 = pre + 0.66F * Lm;
        float end = Math.max(total, pre + Lm + 1.0F);
        float prep = sm(t / pre);
        float rel = 1.0F - sm((t - (pre + L)) / post);                    // 1 while screaming, fades out in the recovery
        float env = c01((t - pre) / 6.0F) * rel;
        RisePose.Out o = base();
        o.torso = -3.0F * prep * rel - 5.0F * bump(t, s1 + 5.0F, 4.0F) - 5.0F * bump(t, s2 + 4.0F, 4.0F)
                + 1.2F * Mth.sin(0.2F * t) * prep * rel;                  // never leans back: a shift forward, a kick forward on each slam
        RisePose.chain(o);
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            float ta = t - 3.0F * i;                                       // the arms are never in step
            float a = RisePose.k(ta, 0, 80, pre, 128, pre + 10, 170, s1, 170, s1 + 7, 26, s1 + 16, 62,
                    r2, 166, s2, 166, s2 + 6, 20, s2 + 16, 56, pre + Lm, 56, end, 80);
            o.arm[i] = a + 3.0F * Mth.sin(0.9F * t + i * 2.3F) * env;
            float r = c01((a - 90.0F) / 60.0F);                            // 0 low, 1 straight up
            o.armRoll[i] = out * (5.0F * (1.0F - r) - 10.0F * r) * Math.max(prep, env);   // arms spread to a V as they rise
            o.armSplay[i] = -out * 8.0F * prep * (1.0F - r) * rel;
        }
        float head = RisePose.k(t, 0, 0, pre, 12, pre + 6, 42, pre + L, 42, total, 0);
        o.head = head - 8.0F * bump(t, s1 + 4.0F, 3.0F) - 8.0F * bump(t, s2 + 4.0F, 3.0F) + 3.0F * Mth.sin(1.1F * t) * env;
        o.headYaw = 0.0F;                                                  // the zombie must not turn: only the head tilts up
        o.headRoll = 6.0F * Mth.sin(0.37F * t) * env;
        return o;
    }

    // ------------------------------------------------------------------------------------------ headshot stagger (physics)
    /**
     * The reaction to a head hit that the zombie survives, worked out from the hit: the bullet gives the head a kick along the way it
     * travelled (a hit from the front snaps the head back, from behind forward, from the side knocks it sideways, off the centre line it
     * twists it); the neck muscles pull it back (a spring, loose enough to swing past and back); the torso follows the head through the
     * neck, later and less (more when the hit was low on the head); the arms are thrown by the body's motion and then reach out to
     * keep the balance. Nothing is keyframed: a different hit makes a different reaction.
     */
    private static final class Body {
        final float[] x = new float[9], v = new float[9];   // 0 head pitch, 1 head roll, 2 head yaw, 3 torso pitch, 4 torso roll, 5/6 arm swing R/L, 7/8 arm splay R/L
    }

    private static RisePose.Out staggerPhysics(float t, State s, int id) {
        java.util.Random rnd = new java.util.Random(id * 7919L + s.start * 31L);
        float omH = 0.26F * (0.9F + 0.2F * rnd.nextFloat()), zH = 0.30F + 0.12F * rnd.nextFloat();      // the neck: stiff, a little loose
        float omT = 0.15F * (0.9F + 0.2F * rnd.nextFloat()), zT = 0.45F + 0.15F * rnd.nextFloat();      // the torso: heavy
        float omA = 0.20F * (0.9F + 0.2F * rnd.nextFloat()), zA = 0.30F + 0.15F * rnd.nextFloat();      // the arms: loose
        float dR = Mth.clamp(s.a, -1.0F, 1.0F), dF = Mth.clamp(s.b, -1.0F, 1.0F);
        float force = c01(s.force / 14.0F);
        float kick = 7.0F + 9.0F * force;                                  // degrees per tick given to the head
        float low = c01((0.95F - s.h) / 0.25F);                            // a hit lower on the head / at the neck moves the torso more
        Body b = new Body();
        // the impulse at t = 0: along the way the bullet travelled
        b.v[0] = -dF * kick;                                               // from the front (dF < 0): the head goes back (pitch > 0)
        b.v[1] = -dR * kick * 1.1F;                                        // travelling to the right: the head rolls to the right (roll < 0)
        b.v[2] = s.lat * kick * 2.0F + (rnd.nextFloat() - 0.5F) * 0.8F;    // off the middle: it twists
        float tg = 0.30F + 0.55F * low;
        b.v[3] = -dF * kick * tg * 0.6F;
        b.v[4] = -dR * kick * tg * 0.6F;
        int n = (int) Math.floor(t);
        float[] prev = null;
        for (int k = 0; k <= n + 1; k++) {
            if (k == n) prev = b.x.clone();
            // neck and torso springs
            for (int i = 0; i < 3; i++) b.v[i] += omH * omH * (0.0F - b.x[i]) - 2.0F * zH * omH * b.v[i];
            for (int i = 3; i < 5; i++) {
                float head = b.x[i - 3 == 0 ? 0 : 1];                      // the neck drags the torso towards where the head is
                b.v[i] += omT * omT * (0.0F - b.x[i]) - 2.0F * zT * omT * b.v[i] + 0.012F * (head - b.x[i]);
            }
            // arms: thrown by the body's motion, then they reach out against the tilt to find the balance
            float tilt = Math.abs(b.x[3]) + 0.5F * Math.abs(b.x[4]) + 0.25F * Math.abs(b.x[0]);
            for (int i = 0; i < 2; i++) {
                float out = i == 0 ? 1.0F : -1.0F;
                float reflex = k > 5 ? c01(tilt / 18.0F) : 0.0F;
                b.v[5 + i] += omA * omA * (-18.0F * reflex - b.x[5 + i]) - 2.0F * zA * omA * b.v[5 + i] - 0.35F * b.v[3] * (i == 0 ? 1.0F : 0.8F);
                b.v[7 + i] += omA * omA * (-out * (14.0F * reflex) - b.x[7 + i]) - 2.0F * zA * omA * b.v[7 + i] + 0.10F * out * Math.abs(b.v[0]);
            }
            for (int i = 0; i < 9; i++) b.x[i] += b.v[i];
        }
        float f = t - n;
        float[] x = new float[9];
        for (int i = 0; i < 9; i++) x[i] = prev[i] + (b.x[i] - prev[i]) * f;   // between the last whole tick and the next
        RisePose.Out o = base();
        o.torso = Mth.clamp(x[3], -25.0F, 25.0F);
        o.roll = Mth.clamp(x[4], -12.0F, 12.0F) * -1.0F;                   // roll > 0 leans to the zombie's left
        RisePose.chain(o);
        o.head = x[0];
        o.headRoll = Mth.clamp(x[1], -40.0F, 40.0F);
        o.headYaw = Mth.clamp(x[2], -40.0F, 40.0F);
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            o.arm[i] = 80.0F + x[5 + i];
            o.armSplay[i] = -out * (6.0F * c01(t / 4.0F)) + x[7 + i];
            o.armRoll[i] = out * 3.0F * Mth.sin(0.6F * t + i) * (float) Math.exp(-t / 14.0F);
        }
        return o;
    }
}
