package com.example.zombieai.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import com.example.zombieai.config.ZombieAIConfig;

import java.util.EnumSet;

/**
 * After walking to a sound and still seeing nobody, the zombie searches: it wanders from spot to spot inside
 * searchRadius (20) of the place the sound came from, at searchSpeed (30%) of its normal speed, for searchSeconds
 * (30). Then PerceptionGoal ends the search and it stands still again.
 */
public class SearchAreaGoal extends Goal {
    private final Mob mob;
    private final PerceptionGoal perception;

    private int pause;
    private int walkTicks;
    private boolean walking;

    public SearchAreaGoal(Mob mob, PerceptionGoal perception) {
        this.mob = mob;
        this.perception = perception;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return perception.isSearching() && mob.getTarget() == null && !perception.hasInvestigation()
                && !perception.isScreaming() && !HeadStagger.active(mob);
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        pause = 0;
        walking = false;
        walkTicks = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        walking = false;
    }

    @Override
    public void tick() {
        if (walking) {
            walkTicks++;
            if (mob.getNavigation().isDone() || walkTicks > 200) {
                walking = false;
                mob.getNavigation().stop();
                pause = 15 + mob.getRandom().nextInt(40);   // look around for a moment
            }
            return;
        }
        if (pause > 0) {
            pause--;
            return;
        }
        Vec3 spot = pickSpot();
        if (spot == null) {
            pause = 20;
            return;
        }
        Path path = mob.getNavigation().createPath(BlockPos.containing(spot), 1);
        if (path != null && mob.getNavigation().moveTo(path, ZombieAIConfig.SEARCH_SPEED.get())) {
            walking = true;
            walkTicks = 0;
        } else {
            pause = 10;
        }
    }

    /** A random standable spot within searchRadius of the sound's origin (a few tries). */
    private Vec3 pickSpot() {
        Vec3 c = perception.searchCenter();
        if (c == null) return null;
        Level level = mob.level();
        double radius = ZombieAIConfig.SEARCH_RADIUS.get();
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
            double r = Math.sqrt(mob.getRandom().nextDouble()) * radius;
            int x = (int) Math.floor(c.x + Math.cos(angle) * r);
            int z = (int) Math.floor(c.z + Math.sin(angle) * r);
            int startY = (int) Math.floor(Math.max(c.y, mob.getY())) + 6;
            for (int y = startY; y >= startY - 18; y--) {
                BlockPos feet = new BlockPos(x, y, z);
                if (!level.hasChunkAt(feet)) break;
                BlockPos below = feet.below();
                if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                        && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                        && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                        && level.getFluidState(feet).isEmpty()) {
                    return new Vec3(x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }
}
