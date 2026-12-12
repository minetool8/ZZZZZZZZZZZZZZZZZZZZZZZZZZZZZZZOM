package com.example.zombieai.client;

import com.example.zombieai.net.HitReactPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/** Client side: remembers the latest hit reaction of each zombie and turns it into animation values. */
public final class HitReactClient {
    private HitReactClient() {}

    public static final int RECOIL_TICKS = 26;

    public static final class Reaction {
        public int kind;
        public long start;
        public float pitchBack, rollRight, twistBack;
    }

    private static final Map<Integer, Reaction> MAP = new HashMap<>();

    public static void accept(HitReactPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (p.kind != HitReactPacket.KIND_RECOIL) { ReactClient.accept(p); return; }
        Entity e = mc.level.getEntity(p.entityId);
        Reaction r = new Reaction();
        r.kind = p.kind;
        r.start = mc.level.getGameTime();
        r.pitchBack = p.pitchBack;
        r.rollRight = p.rollRight;
        r.twistBack = p.twistBack;
        if (MAP.size() > 128) MAP.clear();
        MAP.put(p.entityId, r);
    }

    /** The reaction of this entity if one is still running, with its age in ticks written to age[0]. */
    public static Reaction get(LivingEntity e, float partial, float[] age) {
        Reaction r = MAP.get(e.getId());
        if (r == null) return null;
        float t = (e.level().getGameTime() - r.start) + partial;
        int max = RECOIL_TICKS;
        if (t < 0.0F) t = 0.0F;
        if (t > max) {
            MAP.remove(e.getId());
            return null;
        }
        age[0] = t;
        return r;
    }

    /** 0..1 knock envelope: snaps in within 2 ticks, then dies away. */
    public static float recoilEnvelope(float t) {
        float rise = Math.min(1.0F, t / 2.0F);
        return rise * (float) Math.exp(-Math.max(0.0F, t - 2.0F) / 6.0F);
    }
}
