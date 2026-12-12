package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Water movement of zombies / husks.
 *
 * Vanilla: a mob in water only gets 0.02 x its input as acceleration and 0.8 drag, which is about 80% slower than
 * on land. Here:
 *  - standing in water ONE block deep (fluid height 1 or less): only 20% slower than on land (wadeSpeedFactor);
 *  - deeper water: swimmers (60% of the zombies) move at swimSpeedFactor of their land speed; the rest are left to
 *    vanilla (they sink and wade along the bottom, slowly).
 *
 * How it is done: the speed a zombie reaches on land is 2.2026 * s^2 blocks per tick (s = its speed value; its
 * acceleration is s * s and the 0.546 friction gives a factor 1 / (1 - 0.546)). In water the steady speed is
 * acceleration / (1 - 0.8). To reach a wanted speed v the acceleration must be 0.2 * v, so the missing part is added
 * as a push along the zombie's facing before the vanilla movement of that tick runs.
 */
public final class ZombieWater {
    private ZombieWater() {}

    private static final double LAND_FACTOR = 1.0 / (1.0 - 0.546);   // steady speed / acceleration on land
    private static final double WATER_DRAG = 0.8;
    private static final double WATER_ACCEL = 0.02;

    /** Called every server tick for zombies / husks (start of their tick, before they move). */
    public static void tick(Mob mob) {
        if (!mob.isInWater() || mob.isPassenger() || mob.isNoGravity()) return;
        if (!mob.getMoveControl().hasWanted()) return;   // not walking anywhere: nothing to speed up

        double fluid = mob.getFluidHeight(FluidTags.WATER);
        double factor;
        if (fluid <= 1.0) {
            factor = ZombieAIConfig.WADE_SPEED_FACTOR.get();                 // one block deep
        } else if (ZombieScale.canSwim(mob)) {
            factor = ZombieAIConfig.SWIM_SPEED_FACTOR.get();                 // swimming
        } else {
            return;                                                          // sinks: vanilla
        }

        double s = mob.getSpeed();
        if (s <= 0.0) return;
        double landSpeed = LAND_FACTOR * s * s;                  // blocks per tick on land
        double wanted = landSpeed * factor;
        double accel = (1.0 - WATER_DRAG) * wanted;              // acceleration needed in water
        double extra = accel - WATER_ACCEL * s;                  // vanilla already gives 0.02 * input (input = s)
        if (extra <= 0.0) return;

        double yaw = Math.toRadians(mob.getYRot());
        Vec3 dm = mob.getDeltaMovement();
        mob.setDeltaMovement(dm.x - Math.sin(yaw) * extra, dm.y, dm.z + Math.cos(yaw) * extra);
    }
}
