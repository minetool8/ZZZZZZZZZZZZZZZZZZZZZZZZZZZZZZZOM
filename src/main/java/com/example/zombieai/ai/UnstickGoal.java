package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * Pathfinding fallback. Vanilla pathfinding sometimes refuses to cross blocks that have no collision at all
 * (modded plants, decoration, "air-like" blocks that report themselves as blocked), so a zombie stands still
 * although nothing physically blocks it.
 *
 * When a zombie wants to go somewhere (target or sound) but has not moved for a short while, and the straight
 * line to the goal is physically free (no collision, floor underneath, no lava), it walks straight there with
 * its MoveControl for a moment, ignoring the pathfinder's opinion. Holds no goal flags.
 */
public class UnstickGoal extends Goal {
    private static final int SAMPLE_TICKS = 5;
    private static final int DIRECT_TICKS = 30;

    private final Mob mob;
    private final PerceptionGoal perception;

    private int ticks;
    private Vec3 sampleAt;
    private int stuckSamples;
    private int directLeft;
    private double gx, gy, gz;
    private List<Vec3> follow;
    private int followIdx;
    private int followLeft;
    private Vec3 followGoal;

    // route to another floor: searched a few hundred nodes per tick, then walked
    private PhysicalPath.Search pending;
    private Vec3 pendingGoal;
    private int pendingAge;
    private int lastFloorStart = -1000;

    public UnstickGoal(Mob mob, PerceptionGoal perception) {
        this.mob = mob;
        this.perception = perception;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override public boolean canUse() { return true; }
    @Override public boolean canContinueToUse() { return true; }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    private Vec3 goalPoint() {
        LivingEntity target = mob.getTarget();
        if (target != null) return target.position();
        return perception.hasInvestigation() ? perception.approachPos() : null;
    }

    @Override
    public void tick() {
        if (!mob.isAlive() || mob.level().isClientSide()) return;
        ticks++;
        if (perception.isScreaming() || HeadStagger.active(mob)) {
            cancelRoute();
            return;
        }

        if (pending != null) pendingTick();
        if (follow != null) {
            followTick();
            perception.markRouting(follow != null || pending != null);
            return;
        }
        perception.markRouting(pending != null);
        // Vanilla path following orbits its waypoints on partial blocks (snow layers...): the zombie spins.
        // While such blocks are around, steer along our own route (horizontal waypoints only).
        if (directLeft == 0 && ticks % 10 == 0 && perception.onLowBlocks() && mob.onGround() && !mob.isPassenger()) {
            Vec3 g = goalPoint();
            if (g != null) {
                double gdx = g.x - mob.getX();
                double gdz = g.z - mob.getZ();
                if (gdx * gdx + gdz * gdz > 2.0 * 2.0 && perception.physicalSearch(g, 20)
                        && perception.physPath() != null && !perception.physPath().isEmpty()) {
                    follow = perception.physPath();
                    followGoal = null;
                    followIdx = nearestWaypoint(follow);
                    followLeft = 60;
                    wpTicks = 0;
                    followTick();
                    return;
                }
            }
        }
        if (directLeft > 0) {
            directLeft--;
            Vec3 goal = goalPoint();
            double dx = gx - mob.getX();
            double dz = gz - mob.getZ();
            if (goal == null || dx * dx + dz * dz < 1.0 || mob.isInWaterOrBubble()) {
                directLeft = 0;
                return;
            }
            mob.getMoveControl().setWantedPosition(gx, gy, gz, 1.0D);
            if (mob.horizontalCollision && mob.onGround()) {
                mob.getJumpControl().jump();
            }
            return;
        }

        if (ticks % SAMPLE_TICKS != 0) return;
        Vec3 goal = goalPoint();
        if (goal == null) {
            stuckSamples = 0;
            sampleAt = null;
            return;
        }
        Vec3 here = mob.position();
        if (sampleAt == null) {
            sampleAt = here;
            return;
        }
        double mx = here.x - sampleAt.x;
        double mz = here.z - sampleAt.z;
        sampleAt = here;
        double hx = goal.x - here.x;
        double hz = goal.z - here.z;
        // The goal is on another floor: standing right beneath / above it is NOT arriving.
        boolean otherFloor = ZombieAIConfig.FLOOR_ROUTING.get() && Math.abs(goal.y - here.y) > 1.5;
        boolean closeFlat = hx * hx + hz * hz < 4.0 * 4.0;
        double moveLimit = otherFloor && closeFlat ? 0.35 : 0.08;   // a zombie shuffling beneath its target is stuck
        boolean moving = mx * mx + mz * mz > moveLimit * moveLimit;
        if (moving || (!otherFloor && hx * hx + hz * hz < 1.5 * 1.5)) {
            stuckSamples = 0;
            return;
        }
        if (++stuckSamples < (otherFloor ? 2 : 3)) return;   // ~10-15 ticks standing still
        stuckSamples = 0;
        if (mob.isPassenger()) return;
        if (otherFloor) {
            if (!perception.noFloorRoute(goal)) startFloorSearch(goal);
            return;
        }
        if (Math.abs(goal.y - here.y) > 1.5) return;
        if (!straightLineFree(hx, hz)) {
            // The pathfinder gave up and the straight line is blocked: look for a real walkable route
            // judged by actual collision shapes (vanilla mistakes modded / partial blocks for walls).
            if (perception.physicalSearch(goal) && perception.physPath() != null && !perception.physPath().isEmpty()) {
                follow = perception.physPath();
                followGoal = null;
                followIdx = 0;
                followLeft = 160;
            }
            return;
        }
        gx = goal.x;
        gy = goal.y;
        gz = goal.z;
        directLeft = DIRECT_TICKS;
    }

    private int wpTicks;

    /** First waypoint that is still ahead: the closest one, or the one after it when already standing on it. */
    private int nearestWaypoint(List<Vec3> path) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < path.size(); i++) {
            double dx = path.get(i).x - mob.getX();
            double dz = path.get(i).z - mob.getZ();
            double d = dx * dx + dz * dz;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return bestD < 0.5 * 0.5 ? Math.min(best + 1, path.size()) : best;
    }

    private void followTick() {
        Vec3 goal = goalPoint();
        followLeft--;
        double gdx = goal == null ? 0 : goal.x - mob.getX();
        double gdz = goal == null ? 0 : goal.z - mob.getZ();
        boolean sameFloor = goal != null && Math.abs(goal.y - mob.getY()) <= 1.8;
        if (goal != null && followGoal != null && goal.distanceToSqr(followGoal) > 49.0 && !sameFloor) {
            // The target moved a lot: plan again right away.
            follow = null;
            wpTicks = 0;
            startFloorSearch(goal);
            return;
        }
        if (goal == null || followLeft <= 0 || followIdx >= follow.size() || (gdx * gdx + gdz * gdz < 1.5 * 1.5 && sameFloor)
                || mob.isPassenger() || wpTicks > 40) {
            follow = null;
            wpTicks = 0;
            return;
        }
        Vec3 wp = follow.get(followIdx);
        double dx = wp.x - mob.getX();
        double dz = wp.z - mob.getZ();
        if (dx * dx + dz * dz < 0.5 * 0.5) {   // horizontal only: a waypoint above / below never traps the zombie
            followIdx++;
            wpTicks = 0;
            return;
        }
        wpTicks++;
        mob.getNavigation().stop();   // our route wins over the vanilla (failed / partial) path this tick
        mob.getMoveControl().setWantedPosition(wp.x, wp.y, wp.z, 1.0D);   // MoveControl alone turns the body
        if (mob.onGround() && mob.horizontalCollision) {
            mob.getJumpControl().jump();
        }
    }

    // ------------------------------------------------------------- routes to another floor

    private void startFloorSearch(Vec3 goal) {
        if (pending != null || ticks - lastFloorStart < 30) return;
        if (!PhysicalPath.tryBudget(mob.level().getGameTime())) return;
        lastFloorStart = ticks;
        pending = new PhysicalPath.Search(mob, goal, ZombieAIConfig.FLOOR_ROUTE_MAX_NODES.get());
        pendingGoal = goal;
        pendingAge = 0;
    }

    private void pendingTick() {
        Vec3 goal = goalPoint();
        if (goal == null || goal.distanceToSqr(pendingGoal) > 36.0 || ++pendingAge > 300 || mob.isPassenger()) {
            pending = null;
            return;
        }
        int grant = PhysicalPath.takeNodes(mob.level().getGameTime(), 300);
        if (grant <= 0 || !pending.step(grant)) return;
        PhysicalPath.Result r = pending.result();
        pending = null;
        if (r.path != null && !r.path.isEmpty()) {
            perception.clearNoFloorRoute();
            follow = r.path;
            followIdx = 0;
            followLeft = 400;
            followGoal = goal;
            wpTicks = 0;
        } else if (r.noRoute) {
            perception.setNoFloorRoute(goal);   // really unreachable: the zombie waits beneath it instead
        }
    }

    private void cancelRoute() {
        pending = null;
        follow = null;
        wpTicks = 0;
        perception.markRouting(false);
    }

    @Override
    public void stop() {
        cancelRoute();
    }

    /** True when the zombie could physically walk the straight line: free space, ground below, no lava. */
    private boolean straightLineFree(double hx, double hz) {
        double len = Math.sqrt(hx * hx + hz * hz);
        if (len < 0.5) return false;
        double ux = hx / len;
        double uz = hz / len;
        Level level = mob.level();
        AABB box = mob.getBoundingBox();
        double max = Math.min(len, 16.0);
        for (double d = 0.4; d <= max; d += 0.4) {
            AABB at = box.move(ux * d, 0.0, uz * d);
            if (!level.noCollision(mob, at)) return false;
            BlockPos feet = BlockPos.containing(mob.getX() + ux * d, mob.getY(), mob.getZ() + uz * d);
            if (!level.hasChunkAt(feet)) return false;
            if (level.getFluidState(feet).is(FluidTags.LAVA)) return false;
            boolean ground = false;
            for (int i = 1; i <= 2; i++) {
                BlockPos below = feet.below(i);
                if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                    ground = true;
                    break;
                }
                if (level.getFluidState(below).is(FluidTags.LAVA)) return false;
            }
            if (!ground) return false;
        }
        return true;
    }
}
