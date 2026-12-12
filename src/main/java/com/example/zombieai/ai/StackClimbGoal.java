package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Zombies climb on top of each other to reach a player they cannot reach alone (up a wall, onto a roof...).
 *
 * Minecraft mobs cannot stand on other mobs, so the support is faked: a zombie that is stuck below its goal picks
 * another zombie next to it whose head is within reach, climbs up along it (like a ladder) and then stands on its
 * head, carried at head height, walking towards the goal. Whoever stands up there reaches ledges the ones below
 * could not; several zombies make a pile (a zombie can climb onto one that is itself standing on another).
 * Only this one behaviour of the Enhanced Hordes idea; nothing else from that mod. Holds no goal flags.
 */
public class StackClimbGoal extends Goal {
    private final Mob mob;
    private final PerceptionGoal perception;

    private int ticks;
    private Vec3 sampleAt;
    private int stuckSamples;
    private Zombie support;
    private int cooldown;
    private int onTop;

    public StackClimbGoal(Mob mob, PerceptionGoal perception) {
        this.mob = mob;
        this.perception = perception;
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
        if (!mob.isAlive() || mob.level().isClientSide() || !ZombieAIConfig.STACKING_ENABLED.get()) return;
        ticks++;
        if (cooldown > 0) cooldown--;
        if (perception.isScreaming() || HeadStagger.active(mob) || mob.isInWaterOrBubble()) {
            support = null;
            return;
        }
        Vec3 goal = goalPoint();

        if (support != null) {
            if (goal == null || !support.isAlive() || onTop > 400) {
                release(20);
            } else {
                carry(goal);
            }
            return;
        }
        if (goal == null || cooldown > 0 || ticks % 5 != 0) return;

        Vec3 here = mob.position();
        if (sampleAt == null) {
            sampleAt = here;
            return;
        }
        double mx = here.x - sampleAt.x;
        double mz = here.z - sampleAt.z;
        sampleAt = here;
        double gx = goal.x - here.x;
        double gz = goal.z - here.z;
        double flat = gx * gx + gz * gz;
        if (mx * mx + mz * mz > 0.08 * 0.08 || flat < 1.5 * 1.5 || flat > 16.0 * 16.0) {
            stuckSamples = 0;
            return;
        }
        if (++stuckSamples < 3) return;   // standing still for ~15 ticks
        stuckSamples = 0;

        // Needed when the goal is higher than the zombie can step up, or no route leads there.
        boolean higher = goal.y - mob.getY() >= 1.3;
        if (!higher) {
            Path p = mob.getNavigation().createPath(net.minecraft.core.BlockPos.containing(goal), 1);
            if (p != null && p.canReach()) return;
        }
        Zombie s = findSupport(goal);
        if (s != null) {
            support = s;
            onTop = 0;
        }
    }

    /** Another zombie next to this one, closest to the goal, whose head is within climbing reach. */
    private Zombie findSupport(Vec3 goal) {
        double reach = ZombieAIConfig.STACKING_REACH.get();
        AABB area = mob.getBoundingBox().inflate(1.3, 0.5, 1.3);
        List<Zombie> list = mob.level().getEntitiesOfClass(Zombie.class, area,
                z -> z != mob && z.isAlive() && ZombieScale.applies(z));
        Zombie best = null;
        double bestD = Double.MAX_VALUE;
        for (Zombie z : list) {
            double top = z.getY() + z.getBbHeight();
            double rise = top - mob.getY();
            if (rise < 0.4 || rise > reach) continue;               // its head must be a reachable step above my feet
            if (z.getY() > mob.getY() + 0.3) continue;               // not one standing higher than me
            double d = z.distanceToSqr(goal);
            if (d < bestD) {
                bestD = d;
                best = z;
            }
        }
        return best;
    }

    private void release(int cool) {
        support = null;
        cooldown = cool;
        onTop = 0;
    }

    /** Climb up along the support, then stand on its head and walk towards the goal. */
    private void carry(Vec3 goal) {
        onTop++;
        double top = support.getY() + support.getBbHeight();
        double dx = support.getX() - mob.getX();
        double dz = support.getZ() - mob.getZ();
        double hd = Math.sqrt(dx * dx + dz * dz);
        if (hd > 1.4) {   // left it behind (walked off, or pushed away)
            release(15);
            return;
        }
        net.minecraft.world.phys.Vec3 v = mob.getDeltaMovement();
        double gx = goal.x - mob.getX();
        double gz = goal.z - mob.getZ();
        double gl = Math.max(1.0E-4, Math.sqrt(gx * gx + gz * gz));

        if (mob.getY() < top - 0.05) {
            // climbing: up along the support, pressing against it
            double pull = hd > 0.3 ? 0.05 : 0.0;
            mob.setDeltaMovement(dx / Math.max(hd, 1.0E-4) * pull, 0.32, dz / Math.max(hd, 1.0E-4) * pull);
            mob.hasImpulse = true;
        } else {
            // standing on its head: carried at head height, walking towards the goal
            mob.setPos(mob.getX(), top, mob.getZ());
            mob.setOnGround(true);
            mob.fallDistance = 0.0F;
            mob.setDeltaMovement(gx / gl * 0.1, 0.0, gz / gl * 0.1);
            mob.hasImpulse = true;
            mob.getLookControl().setLookAt(goal.x, goal.y + 1.0, goal.z);
            // walked off its head onto something solid (a ledge): done
            if (hd > 0.95 && mob.level().noCollision(mob, mob.getBoundingBox().move(0.0, -0.3, 0.0)) == false) {
                release(30);
            }
        }
    }
}
