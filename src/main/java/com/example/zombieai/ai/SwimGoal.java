package com.example.zombieai.ai;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.FloatGoal;

/**
 * Lets a zombie swim: it keeps itself on the surface of DEEP water (more than one block). Only the zombies that
 * were rolled as swimmers get it (see {@link ZombieScale#canSwim}); the others sink like vanilla zombies.
 * In water one block deep (standing on the bottom) it does nothing, so they walk there instead of bobbing.
 * The vanilla FloatGoal's constructor also lets the pathfinder plan routes over the water surface.
 */
public class SwimGoal extends FloatGoal {
    private static final double DEEP = 1.15;   // fluid height above which the water is deeper than one block

    private final Mob swimmer;

    public SwimGoal(Mob mob) {
        super(mob);
        this.swimmer = mob;
    }

    @Override
    public boolean canUse() {
        return (swimmer.isInWater() && swimmer.getFluidHeight(FluidTags.WATER) > DEEP) || swimmer.isInLava();
    }
}
