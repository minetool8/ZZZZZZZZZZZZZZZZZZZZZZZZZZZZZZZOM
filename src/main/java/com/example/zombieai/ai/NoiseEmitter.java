package com.example.zombieai.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A noise made by something other than Zombie Awareness (breaking bottles, door bashing): zombies in range come to it. */
public final class NoiseEmitter {
    private NoiseEmitter() {}

    public static void emit(ServerLevel level, Vec3 pos, double radius, NoiseKind kind) {
        for (Zombie z : level.getEntitiesOfClass(Zombie.class, new AABB(pos, pos).inflate(radius), ZombieScale::applies)) {
            if (!z.isAlive()) continue;
            double dist = z.position().distanceTo(pos);
            if (dist > radius) continue;
            PerceptionGoal goal = PerceptionGoal.of(z);
            if (goal != null) {
                goal.hear(pos, 2.0, true, kind, dist);
            }
        }
    }
}
