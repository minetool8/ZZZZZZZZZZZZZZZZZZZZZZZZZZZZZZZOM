package com.example.zombieai.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** Highest priority while a headshot stagger / fall runs: takes the movement, look and jump slots so no other goal moves the zombie. */
public class StaggerGoal extends Goal {
    private final Mob mob;

    public StaggerGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override public boolean canUse() { return HeadStagger.active(mob); }
    @Override public boolean canContinueToUse() { return HeadStagger.active(mob); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { mob.getNavigation().stop(); }
    @Override public void tick() { mob.getNavigation().stop(); }
}
