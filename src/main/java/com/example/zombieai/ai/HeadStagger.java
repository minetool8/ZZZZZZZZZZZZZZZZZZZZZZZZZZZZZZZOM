package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.config.ZombieAIConfig;
import com.example.zombieai.net.HitReactPacket;
import com.example.zombieai.net.RisePacket;
import com.example.zombieai.net.ZombieNet;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Surviving headshots. A head hit that does not kill a standing zombie makes it stagger (head snaps back, arms flail, ~0.5
 * block of knockback); now and then (headFallChance) it loses its balance completely and falls on its back, then gets up
 * with a short, simple get-up (variation 5 of the client pose system, the four real get-ups are untouched).
 * While it lasts the zombie cannot walk, turn or attack; afterwards its goals simply pick up again (chase / idle).
 * The animation itself is client side ({@code ReactClient}, {@code RiseClient}).
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class HeadStagger {
    private HeadStagger() {}

    public static final int STAGGER_TICKS = 46;
    private static final int KNOCK_TICKS = 14;   // after this the zombie stands still again
    private static final int FALL_KNOCK_TICKS = 8;   // the fall: the push is over earlier, then the hitbox becomes the lying body

    private static final class State {
        long start, end;
        boolean fall, pushed, landed;
        int variant = RiseMath.HEADSHOT_FALL;
        float yaw;
        double kx, kz;
    }

    private static final Map<Mob, State> STATES = new WeakHashMap<>();
    private static final Map<Mob, HitReaction.Hit> PENDING = new WeakHashMap<>();

    /** True while a headshot stagger / fall is running: movement, turning and attacking are locked. */
    public static boolean active(Mob mob) {
        State st = STATES.get(mob);
        return st != null && mob.isAlive() && mob.level().getGameTime() < st.end;
    }

    /** Called when a hit has been located (before damage is applied): remembered until the damage is known. */
    public static void note(Mob mob, HitReaction.Hit hit) {
        if (hit != null && hit.head(mob)) PENDING.put(mob, hit); else PENDING.remove(mob);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || PENDING.isEmpty()) return;
        HitReaction.Hit hit = PENDING.remove(mob);
        if (hit == null || !ZombieScale.applies(mob)) return;
        float amount = event.getAmount();
        if (amount <= 0.0F || mob.getHealth() - amount <= 0.0F) return;   // only when the zombie survives
        trigger(mob, hit, amount);
    }

    private static boolean canReact(Mob mob) {
        if (!ZombieAIConfig.HEAD_STAGGER_ENABLED.get() || !mob.isAlive() || mob.isBaby() || mob.isNoAi()) return false;
        if (mob.getPose() != Pose.STANDING || mob.getBbHeight() < 1.2F) return false;   // crawling / lying / swimming
        if (!mob.onGround() || mob.isInWaterOrBubble() || mob.isPassenger()) return false;
        if (mob.getPersistentData().getBoolean("zombieai_rising")) return false;       // a real get-up is playing
        if (BodyHeal.crawling(mob)) return false;                                        // crawling on an injured leg
        PerceptionGoal g = PerceptionGoal.of(mob);
        if (g != null && g.isScreaming()) return false;
        return !active(mob);
    }

    private static void trigger(Mob mob, HitReaction.Hit hit, float amount) {
        if (!canReact(mob)) return;
        boolean fall = mob.getRandom().nextDouble() < ZombieAIConfig.HEAD_FALL_CHANCE.get();
        HitDirection dir = HitDirection.of(hit);   // from the right / left / behind, or DEFAULT (front / not sure)
        begin(mob, hit, dir, fall, amount);
    }

    /**
     * /zombieai test ...: plays one headshot reaction on a zombie whatever the conditions (no real hit needed).
     * Started a few ticks later so the clients are already tracking a zombie that has just been spawned.
     */
    public static void test(Mob mob, HitDirection dir, boolean fall) {
        double dF = dir == HitDirection.FROM_BEHIND ? 1.0 : dir == HitDirection.DEFAULT ? -1.0 : 0.0;   // the way the shot travels
        double dR = dir == HitDirection.FROM_LEFT ? 1.0 : dir == HitDirection.FROM_RIGHT ? -1.0 : 0.0;
        HitReaction.Hit hit = new HitReaction.Hit(0.9, dF, dR, 0.0);
        net.minecraft.server.MinecraftServer srv = mob.getServer();
        if (srv == null) return;
        srv.tell(new net.minecraft.server.TickTask(srv.getTickCount() + 5, () -> {
            if (mob.isAlive()) begin(mob, hit, dir, fall, 8.0F);
        }));
    }

    private static void begin(Mob mob, HitReaction.Hit hit, HitDirection dir, boolean fall, float amount) {
        if (fall) {
            // No scripted fall any more: the zombie goes down as a physics ragdoll (the same entity), pushed the way the shot travelled,
            // and gets up from wherever it lies. Only when that is impossible (no PixelGore) does it just stagger.
            double rad0 = Math.toRadians(mob.yBodyRot);
            double fx0 = -Math.sin(rad0), fz0 = Math.cos(rad0), rx0 = -Math.cos(rad0), rz0 = -Math.sin(rad0);
            double dx0 = fx0 * hit.dF() + rx0 * hit.dR(), dz0 = fz0 * hit.dF() + rz0 * hit.dR();
            double len0 = Math.sqrt(dx0 * dx0 + dz0 * dz0);
            if (len0 < 1.0E-3) { dx0 = -fx0; dz0 = -fz0; len0 = 1.0; }
            double v0 = 0.16 + 0.10 * mob.getRandom().nextDouble();
            double spin0 = (hit.dR() != 0.0 ? Math.signum(hit.dR()) : (mob.getRandom().nextBoolean() ? 1.0 : -1.0)) * (0.2 + 0.2 * mob.getRandom().nextDouble());
            if (FakeDeath.begin(mob, new net.minecraft.world.phys.Vec3(dx0 / len0 * v0, 0.07, dz0 / len0 * v0), spin0, FakeDeath.CTX_DAZED)) return;
            fall = false;
        }
        State st = new State();
        st.start = mob.level().getGameTime();
        st.variant = dir.fallVariant();
        st.end = st.start + (fall ? RiseMath.total(st.variant) : STAGGER_TICKS - 2);
        st.fall = fall;
        st.yaw = mob.yBodyRot;

        // push along the way the bullet / blow travelled (about half a block)
        double rad = Math.toRadians(mob.yBodyRot);
        double fx = -Math.sin(rad), fz = Math.cos(rad), rx = -Math.cos(rad), rz = -Math.sin(rad);
        double dx = fx * hit.dF() + rx * hit.dR(), dz = fz * hit.dF() + rz * hit.dR();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) { dx = -fx; dz = -fz; len = 1.0; }
        double v = 0.23 * ZombieAIConfig.HEAD_KNOCKBACK_BLOCKS.get() / 0.5;   // ground friction makes this slide ~0.5 blocks
        st.kx = dx / len * v;
        st.kz = dz / len * v;
        STATES.put(mob, st);
        mob.getNavigation().stop();

        if (fall) {
            ZombieNet.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                    new RisePacket(mob.getId(), RiseMath.total(st.variant), st.variant, 0.0F, 0, null, true));
        } else {
            ZombieNet.sendToTracking(mob, new HitReactPacket(mob.getId(), HitReactPacket.KIND_STAGGER,
                    (float) Math.max(-1.0, Math.min(1.0, hit.dR())), (float) hit.dF(), (float) dir.ordinal(),
                    (float) hit.h(), (float) hit.lateral(), amount));   // where the bullet hit and how hard: the client works the reaction out from them
        }
    }

    /** Holds the zombie: no walking input, no turning; the knock slides it a little, then it stands still. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (STATES.isEmpty() || !(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        State st = STATES.get(mob);
        if (st == null) return;
        long now = mob.level().getGameTime();
        if (!mob.isAlive() || now >= st.end) {
            STATES.remove(mob);
            BodyBox.clear(mob);   // normal hitbox again
            return;
        }
        long age = now - st.start;
        mob.getNavigation().stop();
        mob.xxa = 0.0F;
        mob.zza = 0.0F;
        mob.setSpeed(0.0F);
        mob.setYRot(st.yaw);
        mob.yRotO = st.yaw;
        mob.yBodyRot = st.yaw;
        mob.yBodyRotO = st.yaw;
        mob.setYHeadRot(st.yaw);
        mob.yHeadRotO = st.yaw;
        Vec3 dm = mob.getDeltaMovement();
        if (!st.pushed && age >= 1) {   // a tick later, so the vanilla knockback of the same hit cannot overwrite it
            st.pushed = true;
            mob.setDeltaMovement(st.kx, Math.max(dm.y, 0.0), st.kz);
            mob.hurtMarked = true;
        } else if (age >= (st.fall ? FALL_KNOCK_TICKS : KNOCK_TICKS)) {
            mob.setDeltaMovement(0.0, dm.y, 0.0);
        }
        if (st.fall && !st.landed && age >= RisePose.groundContact(st.variant)) {
            st.landed = true;   // the body hits the ground: the thud (never on death - this only runs for a zombie that is alive)
            mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), com.example.zombieai.ModSounds.BODY_FALL.get(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 1.0F, 0.92F + mob.getRandom().nextFloat() * 0.16F);
        }
        if (st.fall && age >= FALL_KNOCK_TICKS) {
            // Lying on the ground: the hitbox is the animated body. The mob does not tick (no move() that would
            // re-centre its position on the box); BodyBoxEvents keeps its hurt timers running.
            boolean held = false;
            try {
                event.setCanceled(true);
                held = true;
            } catch (UnsupportedOperationException ex) {
                // not cancelable here: the zombie keeps ticking, so the ordinary hitbox stays (move() would re-centre it)
            }
            if (held) BodyBox.apply(mob, st.variant, (float) age, 0.0F);
        }
    }
}
