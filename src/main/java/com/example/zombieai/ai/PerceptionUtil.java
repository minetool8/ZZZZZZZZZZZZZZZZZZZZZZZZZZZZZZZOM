package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PerceptionUtil {
    private PerceptionUtil() {}

    /**
     * Vision check: within range, (optionally) inside the mob's field of view, and an unobstructed
     * visual ray from the mob's eyes to one of three points on the target.
     * VISUAL clipping lets sight pass through glass. Hearing never calls this.
     *
     * @param useFov true when first noticing someone (must be in front of the zombie);
     *               false when it is already tracking the target (it turns to follow it).
     */
    public static boolean canSee(Mob mob, LivingEntity target, double sightDistance, boolean useFov) {
        double range = sightDistance;
        if (ZombieAIConfig.USE_VISIBILITY_MODIFIERS.get()) {
            double vis = target.getVisibilityPercent(mob);   // invisibility, mob heads, ...
            if (target.isDiscrete()) {
                vis /= 0.8;                                  // drop vanilla's own sneak factor, we use ours below
            }
            range *= vis;
        }
        if (target.isDiscrete()) {
            range *= ZombieAIConfig.SNEAK_SIGHT_MULTIPLIER.get();   // sneaking: only ~10% range, but not invisible
        }
        if (mob.distanceToSqr(target) > range * range) {
            return false;
        }
        Level level = mob.level();
        Vec3 from = mob.getEyePosition();
        Vec3 view = mob.getViewVector(1.0F);   // where the head is facing
        double cosHalfFov = Math.cos(Math.toRadians(ZombieAIConfig.FIELD_OF_VIEW.get() * 0.5));

        // Several points (centre line + both sides), so a target half hidden behind a partial block
        // (vertical slab, pane, fence...) is still seen, exactly like a player would see it.
        Vec3 flat = new Vec3(target.getX() - from.x, 0.0, target.getZ() - from.z);
        double fl = flat.length();
        Vec3 side = fl > 1.0E-4 ? new Vec3(-flat.z / fl, 0.0, flat.x / fl).scale(target.getBbWidth() * 0.45) : Vec3.ZERO;
        Vec3 mid = target.position().add(0, target.getBbHeight() * 0.5, 0);
        Vec3[] points = {
                target.getEyePosition(),
                mid,
                target.position().add(0, 0.2, 0),
                mid.add(side),
                mid.subtract(side),
                target.getEyePosition().add(side),
                target.getEyePosition().subtract(side)
        };
        for (Vec3 to : points) {
            if (useFov) {
                Vec3 dir = to.subtract(from);
                double len = dir.length();
                if (len > 1.0E-4 && view.dot(dir) / len < cosHalfFov) {
                    continue; // outside the field of view
                }
            }
            if (rayClear(level, from, to)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sight line through the world's REAL shapes. A block only blocks the ray where the ray actually hits its
     * shape, and only if it is both visible AND solid: vertical slabs, stairs, fences, panes, bars, trapdoors
     * and modded partial blocks are seen past exactly like a player sees past them; glass, leaves, plants and
     * other non-solid blocks never block.
     */
    private static boolean rayClear(Level level, Vec3 from, Vec3 to) {
        double len = from.distanceTo(to);
        int steps = Math.max(1, (int) Math.ceil(len / 0.2));
        BlockPos last = null;
        for (int i = 0; i <= steps; i++) {
            Vec3 p = from.lerp(to, i / (double) steps);
            BlockPos pos = BlockPos.containing(p);
            if (pos.equals(last)) continue;
            last = pos;
            if (!level.hasChunkAt(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            VoxelShape visual = state.getVisualShape(level, pos, CollisionContext.empty());
            if (visual.isEmpty()) continue;
            VoxelShape solid = state.getCollisionShape(level, pos);
            if (solid.isEmpty()) continue;
            if (visual.clip(from, to, pos) != null && solid.clip(from, to, pos) != null) {
                return false;
            }
        }
        return true;
    }

    /** True while idle zombies should be frozen: night or rain (only in dimensions that have them). */
    public static boolean isDormantTime(Level level) {
        if (ZombieAIConfig.DORMANT_IN_RAIN.get() && level.dimensionType().hasSkyLight() && level.isRaining()) {
            return true;
        }
        if (ZombieAIConfig.DORMANT_AT_NIGHT.get() && !level.dimensionType().hasFixedTime()) {
            long t = level.getDayTime() % 24000L;
            return t >= 13000L && t < 23000L;
        }
        return false;
    }

    /** True while idle zombies must stand completely still: always in "still until sound" mode, else night/rain. */
    public static boolean isStillTime(Level level) {
        return ZombieAIConfig.STILL_UNTIL_SOUND.get() || isDormantTime(level);
    }

    /** Counts opaque solid blocks along the straight line between two points (for sound muffling). */
    public static int countOccluders(Level level, Vec3 from, Vec3 to) {
        return countOccluders(level, from, to, Integer.MAX_VALUE);
    }

    /** Same, but stops counting as soon as the result is above maxCount (saves block lookups). */
    public static int countOccluders(Level level, Vec3 from, Vec3 to, int maxCount) {
        double length = from.distanceTo(to);
        int steps = (int) Math.ceil(length * 2.0);
        if (steps < 2) {
            return 0;
        }
        Vec3 delta = to.subtract(from).scale(1.0 / steps);
        BlockPos last = null;
        int count = 0;
        for (int i = 1; i < steps; i++) {
            Vec3 p = from.add(delta.scale(i));
            BlockPos pos = BlockPos.containing(p);
            if (pos.equals(last)) {
                continue;
            }
            last = pos;
            if (!level.hasChunkAt(pos)) {
                count++; // unloaded = treat as solid, and never force-load chunks
                if (count > maxCount) return count;
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isSolidRender(level, pos)) {
                count++;
                if (count > maxCount) return count;
            }
        }
        return count;
    }
}
