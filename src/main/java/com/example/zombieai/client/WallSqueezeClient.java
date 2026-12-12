package com.example.zombieai.client;

import com.example.zombieai.ai.ZombieScale;
import com.example.zombieai.config.ZombieAIConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The wall squeeze of Touch'n Motion, for zombies (hitbox part only, none of its other animations).
 *
 * Touch'n Motion measures how much room the body has to its right and left. When the hitbox gets too close to a
 * wall the body is shifted away from it (at most 1.5 model pixels) and, once the wall is touching the hitbox, turned
 * sideways (up to 68 degrees) so the shoulders fit. Touch'n Motion only does that for players: its code is tied to
 * AbstractClientPlayer and to the EMF compat layer, so it cannot be switched on for other mobs. This class repeats
 * the same measurement (same constants) for zombies and husks and applies it to the render PoseStack, i.e. to the
 * whole model. Nothing inside the model is touched, so Fresh Animations (EMF / CEM) keeps animating the limbs
 * exactly as before and just sees a model that stands a little to the side / a little turned.
 *
 * Measurements run every second client tick per zombie (18 short rays); the values are smoothed every frame with
 * the same 0.12 s follow time Touch'n Motion uses.
 */
public final class WallSqueezeClient {
    private WallSqueezeClient() {}

    // ---- Touch'n Motion's constants (WallSqueeze): model pixel = 0.05859375 blocks
    private static final double PIXEL = 0.05859375;
    private static final double NEED = 0.47875;        // room wanted beside the body, from its centre
    private static final double LOOK = 0.75;           // how far to look for a wall
    private static final double MAX_SHIFT_PX = 1.5;    // most the body is shifted sideways
    private static final double TURN_FULL_PX = 1.5;    // pressure (beyond the shift) at which the turn is complete
    private static final double SECONDS = 0.12;        // smoothing time
    private static final double[] HEIGHTS = {0.45, 0.9, 1.4};   // ray heights above the feet (x scale)
    private static final double[] ALONG = {-0.14, 0.0, 0.14};   // ray offsets along the facing (x scale)

    private static final class State {
        double roomRight = LOOK, roomLeft = LOOK;
        long measuredTick = Long.MIN_VALUE;
        long lastNanos;
        long lastUsedNanos;
        float shiftPx;      // + = toward the zombie's right
        float turn;         // degrees, + = turn left (wall on the right)
        int side = 1;       // +1: the wall that presses harder is on the right
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static float lastTurn;

    /** The turn (degrees about the vertical axis) of the frame {@link #push} just pushed. */
    public static float lastTurnDegrees() {
        return lastTurn;
    }

    /**
     * Pushes one pose onto the stack (shift + turn) when the zombie is close to a wall. The caller pops it after the
     * entity is drawn.
     * @return true when a pose was pushed
     */
    public static boolean push(LivingEntity e, PoseStack ps, float partial) {
        lastTurn = 0.0F;
        if (!ZombieAIConfig.WALL_SQUEEZE_ENABLED.get()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.level() != mc.level) return false;
        double range = ZombieAIConfig.WALL_SQUEEZE_RANGE.get();
        if (e.distanceToSqr(mc.player) > range * range) return false;

        long nowNs = System.nanoTime();
        State st = STATES.get(e.getId());
        if (st == null) {
            if (!eligible(e)) return false;   // nothing to start with
            if (STATES.size() > 256) prune(nowNs);
            st = new State();
            st.lastNanos = nowNs;
            STATES.put(e.getId(), st);
        }
        st.lastUsedNanos = nowNs;

        float s = ZombieScale.of(e);
        boolean on = eligible(e);

        // ---- measure (every 2nd tick, staggered by entity id)
        Level level = e.level();
        long tick = level.getGameTime();
        if (st.measuredTick != tick && (tick + e.getId()) % 2 == 0) {
            st.measuredTick = tick;
            if (on) measure(e, st, level, s); else { st.roomRight = LOOK * s; st.roomLeft = LOOK * s; }
        }

        // ---- target values from the two clearances (Touch'n Motion's formulas)
        double px = PIXEL * s;
        double need = NEED * s;
        double cR = on ? Math.max(0.0, need - st.roomRight) / px : 0.0;   // how far the right wall is inside the margin, px
        double cL = on ? Math.max(0.0, need - st.roomLeft) / px : 0.0;
        double shiftTarget = Math.min(MAX_SHIFT_PX, cL) - Math.min(MAX_SHIFT_PX, cR);   // away from the closer wall
        double excess = Math.max(0.0, cL - MAX_SHIFT_PX) + Math.max(0.0, cR - MAX_SHIFT_PX);
        if (Math.abs(cR - cL) > 0.5) st.side = cR > cL ? 1 : -1;   // keeps its side when both walls press equally
        double turnTarget = on
                ? ZombieAIConfig.WALL_SQUEEZE_MAX_TURN.get() * smooth(excess / TURN_FULL_PX) * st.side
                : 0.0;

        // ---- smooth, once per frame
        double dt = Mth.clamp((nowNs - st.lastNanos) / 1.0E9, 0.0, 0.1);
        if (dt > 1.0E-4) {
            st.lastNanos = nowNs;
            double k = 1.0 - Math.exp(-dt / SECONDS);
            st.shiftPx += (float) ((shiftTarget - st.shiftPx) * k);
            st.turn += (float) ((turnTarget - st.turn) * k);
        }
        if (Math.abs(st.shiftPx) < 0.01F && Math.abs(st.turn) < 0.1F) return false;

        // ---- apply: shift along the zombie's right, then turn about its vertical axis
        double rad = Math.toRadians(Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot));
        double rightX = -Math.cos(rad);
        double rightZ = -Math.sin(rad);
        double shift = st.shiftPx * px / s;   // the mod's size scaling is already on the stack: divide it out
        ps.pushPose();
        ps.translate(rightX * shift, 0.0, rightZ * shift);
        ps.mulPose(Axis.YP.rotationDegrees(st.turn));
        lastTurn = st.turn;
        return true;
    }

    /** Only a zombie that stands / walks on the ground, alive, not screaming and not riding is squeezed. */
    private static boolean eligible(LivingEntity e) {
        return e.isAlive() && e.deathTime == 0 && e.onGround() && !e.isInWater() && !e.isPassenger()
                && !e.isInvisible() && e.getTicksFrozen() < 190 && !ReactClient.active(e);   // scream / stagger pose playing
    }

    private static void measure(LivingEntity e, State st, Level level, float s) {
        double rad = Math.toRadians(e.yBodyRot);
        double rx = -Math.cos(rad);
        double rz = -Math.sin(rad);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double look = LOOK * s;
        double right = look;
        double left = look;
        for (double h : HEIGHTS) {
            double y = e.getY() + h * s;
            for (double a : ALONG) {
                double cx = e.getX() + fx * a * s;
                double cz = e.getZ() + fz * a * s;
                right = Math.min(right, ray(level, e, cx, y, cz, rx, rz, look));
                left = Math.min(left, ray(level, e, cx, y, cz, -rx, -rz, look));
            }
        }
        st.roomRight = right;
        st.roomLeft = left;
    }

    /** Distance from the point to the first block collision along the horizontal direction, or {@code max}. */
    private static double ray(Level level, LivingEntity e, double x, double y, double z, double dx, double dz, double max) {
        Vec3 from = new Vec3(x, y, z);
        Vec3 to = new Vec3(x + dx * max, y, z + dz * max);
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        return hit.getType() == HitResult.Type.MISS ? max : from.distanceTo(hit.getLocation());
    }

    private static double smooth(double u) {
        u = Mth.clamp(u, 0.0, 1.0);
        return u * u * (3.0 - 2.0 * u);
    }

    private static void prune(long nowNs) {
        Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            if (nowNs - it.next().getValue().lastUsedNanos > 5_000_000_000L) it.remove();
        }
        if (STATES.size() > 512) STATES.clear();
    }
}
