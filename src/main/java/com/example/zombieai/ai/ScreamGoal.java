package com.example.zombieai.ai;

import com.example.zombieai.ModSounds;
import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * The scream, in three parts (the pose is drawn by the client, see ReactClient):
 *  1. PREPARE (2 s): arms start to lift, the upper body shifts a little, legs stay planted.
 *  2. SCREAM: the custom scream sound (several copies stacked = loud); arms go up and are slammed down, only the head
 *     tilts up. The zombies around are called.
 *  3. RECOVERY (2 s): arms and head ease back, then it walks / runs on.
 * The whole time the zombie is really locked: no walking input, no sliding, no push, no turning (zombies and Undread).
 * Highest priority (0) so nothing interrupts it.
 */
public class ScreamGoal extends Goal {
    private final Mob mob;
    private final PerceptionGoal perception;

    private float lockYaw;
    private double lockX, lockZ;
    private double jyaw;
    private double jh = 8.0;

    public ScreamGoal(Mob mob, PerceptionGoal perception) {
        this.mob = mob;
        this.perception = perception;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() { return perception.isScreaming(); }
    @Override public boolean canContinueToUse() { return perception.isScreaming(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        mob.getNavigation().stop();
        lockYaw = mob.yBodyRot;
        lockX = mob.getX();
        lockZ = mob.getZ();
        com.example.zombieai.net.ZombieNet.sendToTracking(mob, new com.example.zombieai.net.HitReactPacket(mob.getId(),
                com.example.zombieai.net.HitReactPacket.KIND_SCREAM, PerceptionGoal.SCREAM_PRE, perception.screamTotal(), PerceptionGoal.SCREAM_POST));
        jyaw = 0.0;
        jh = 9.0;
    }

    @Override
    public void tick() {
        int e = perception.screamElapsed();
        int screamStart = PerceptionGoal.SCREAM_PRE;
        int screamEnd = perception.screamTotal() - PerceptionGoal.SCREAM_POST;
        RandomSource r = mob.getRandom();
        mob.getNavigation().stop();

        // Real movement + rotation lock (zombies and Undread alike): no walking input, no sliding, no being pushed
        // away, no turning. The scream pose itself is drawn by the client from the packet sent in start().
        mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0.0D);
        mob.xxa = 0.0F;
        mob.zza = 0.0F;
        mob.setSpeed(0.0F);
        net.minecraft.world.phys.Vec3 dm = mob.getDeltaMovement();
        mob.setDeltaMovement(0.0, dm.y, 0.0);
        if (mob.distanceToSqr(lockX, mob.getY(), lockZ) > 0.0025) mob.setPos(lockX, mob.getY(), lockZ);
        mob.setYRot(lockYaw);
        mob.yRotO = lockYaw;
        mob.yBodyRot = lockYaw;
        mob.yBodyRotO = lockYaw;
        mob.setYHeadRot(lockYaw);
        mob.yHeadRotO = lockYaw;

        // the head looks straight ahead (and up): it never turns sideways, the client animates the head tilt
        double a = Math.toRadians(lockYaw);
        double tx = mob.getX() - Math.sin(a) * 2.0;
        double tz = mob.getZ() + Math.cos(a) * 2.0;
        mob.getLookControl().setLookAt(tx, mob.getEyeY() + 4.0, tz, 70.0F, 70.0F);

        if (e == screamStart) {
            float vol = ZombieAIConfig.SCREAM_VOLUME.get().floatValue();
            int layers = ZombieAIConfig.SCREAM_LAYERS.get();
            // Stacked copies add up (one sound is capped at 100%); a tiny pitch spread keeps them from cancelling out.
            if (ZombieAIConfig.SCREAM_PLAY_ALL.get()) {
                for (var snd : ModSounds.SCREAMS) {
                    layer(snd.get(), vol, Math.max(1, layers / 2));
                }
            } else {
                layer(ModSounds.SCREAMS.get(perception.screamVariant()).get(), vol, layers);
            }
            perception.callPack();   // every zombie in the radius hears it
        }
        perception.screamStep();
    }

    private void layer(net.minecraft.sounds.SoundEvent sound, float vol, int copies) {
        for (int i = 0; i < copies; i++) {
            float pitch = 1.0F + (i - copies / 2.0F) * 0.008F;
            mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), sound, SoundSource.HOSTILE, vol, pitch);
        }
    }

    @Override
    public void stop() {
        mob.setTicksFrozen(0);
    }
}
