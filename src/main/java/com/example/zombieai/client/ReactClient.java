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

    private static final class State { int kind; long start; float a, b, c; }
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
        s.a = p.pitchBack; s.b = p.rollRight; s.c = p.twistBack;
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
            int var = Math.round(s.c);   // 0 default, 1 shot from the right, 2 from the left, 3 from behind
            r.out = var >= 1 && var <= 3 ? staggerDir(t, var) : stagger(t, s.a, s.b);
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

    // ------------------------------------------------------------------------------------------ directional headshot staggers
    /**
     * The headshot stagger by direction (the default one, from the front, is {@link #stagger}):
     * 1 shot from the right: the head is knocked to the left, the upper body is thrown off balance and swings back past upright;
     * 2 shot from the left: the head is knocked to the right, the torso reacts slightly;
     * 3 shot from behind: the head snaps forward and creeps back, the upper body jerks forward, the arms are thrown forward.
     * Roll: > 0 leans to the zombie's left.
     */
    private static RisePose.Out staggerDir(float t, int var) {
        float T = STAGGER_TICKS;
        float fin = 1.0F - sm((t - 30.0F) / 14.0F);
        float dec = (float) Math.exp(-Math.max(0.0F, t - 3.0F) / 14.0F);
        float sgn = var == 1 ? 1.0F : -1.0F;                              // toward the side the head is knocked to (left = +)
        RisePose.Out o = base();
        if (var == 3) {
            o.torso = (-14.0F * bump(t, 3.0F, 3.0F) - 5.0F * Mth.sin(0.45F * (t - 3.0F)) * dec * sm((t - 3.0F) / 3.0F)) * fin;
            o.head = RisePose.k(t, 0, 0, 2.5F, -36, 9, -30, 26, -12, T, 0);   // snaps forward, then slowly back
            o.headRoll = 4.0F * Mth.sin(0.5F * t) * dec;
        } else {
            o.roll = sgn * (7.0F * bump(t, 3.0F, 3.0F) - 4.0F * bump(t, 12.0F, 5.0F) + 2.0F * Mth.sin(0.4F * (t - 6.0F)) * dec * sm((t - 6.0F) / 4.0F)) * fin;
            o.torso = (-3.0F * bump(t, 3.0F, 3.0F) + 3.0F * Mth.sin(0.45F * (t - 3.0F)) * dec * sm((t - 3.0F) / 3.0F)) * fin;
            o.head = RisePose.k(t, 0, 0, 2.5F, 14, 10, 8, T, 0);
            o.headRoll = sgn * RisePose.k(t, 0, 0, 2.5F, var == 1 ? 34 : 30, 10, 22, 26, 8, T, 0);   // knocked to the far side, then back
            o.headYaw = -sgn * 7.0F * Mth.sin(0.35F * t) * dec;
        }
        RisePose.chain(o);
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            float spread = sm(t / 3.0F) * (1.0F - sm((t - 14.0F) / 18.0F));
            float side = var == 3 ? 0.0F : (out * sgn < 0.0F ? 1.0F : 0.0F);   // the arm on the side it tips toward reaches out to catch itself
            float flail = Mth.sin(0.5F * t + i * Mth.PI) * 16.0F * dec * sm((t - 3.0F) / 3.0F);
            o.arm[i] = 80.0F - 14.0F * spread + flail + (var == 3 ? 34.0F * bump(t, 5.0F, 5.0F) : 22.0F * side * bump(t, 6.0F, 6.0F));
            o.armSplay[i] = -out * (12.0F * spread + 8.0F * side * spread + 7.0F * Mth.sin(0.45F * t + i * 2.0F) * dec);
            o.armRoll[i] = out * 3.0F * Mth.sin(0.6F * t + i) * dec;
        }
        return o;
    }

    // ------------------------------------------------------------------------------------------ headshot stagger
    /** @param dR hit direction toward the zombie's right, @param dF along its facing (-1 = shot from the front) */
    private static RisePose.Out stagger(float t, float dR, float dF) {
        float T = STAGGER_TICKS;
        float fin = 1.0F - sm((t - 30.0F) / 14.0F);                       // everything settles by the end
        float dec = (float) Math.exp(-Math.max(0.0F, t - 3.0F) / 14.0F);
        float side = Mth.clamp(dR, -1.0F, 1.0F);
        float back = dF <= 0.0F ? 1.0F : -0.6F;                           // shot from the front: knocked backwards
        RisePose.Out o = base();
        o.torso = back * (15.0F * bump(t, 3.0F, 3.0F) + 7.0F * Mth.sin(0.45F * (t - 3.0F)) * dec * sm((t - 3.0F) / 3.0F)) * fin;
        RisePose.chain(o);
        for (int i = 0; i < 2; i++) {
            float out = i == 0 ? 1.0F : -1.0F;
            float flail = Mth.sin(0.5F * t + i * Mth.PI) * 18.0F * dec;
            float spread = sm(t / 3.0F) * (1.0F - sm((t - 14.0F) / 18.0F));
            o.arm[i] = 80.0F - 28.0F * spread + flail * sm((t - 3.0F) / 3.0F);
            o.armSplay[i] = -out * (14.0F * spread + 7.0F * Mth.sin(0.45F * t + i * 2.0F) * dec);
            o.armRoll[i] = out * 3.0F * Mth.sin(0.6F * t + i) * dec;
        }
        // the head snaps back at once, then slowly rolls up to look at the sky, then settles
        o.head = RisePose.k(t, 0, 0, 2.5F, 32, 8, 26, 24, 52, 34, 30, T, 0);
        o.headRoll = side * 12.0F * sm(t / 3.0F) * (1.0F - sm((t - 24.0F) / 18.0F)) + 4.0F * Mth.sin(0.5F * t) * dec;
        o.headYaw = 6.0F * Mth.sin(0.35F * t) * dec;
        return o;
    }
}
