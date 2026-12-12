package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.command.ZombieAICommand;
import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class ZombieAIEvents {
    private static final UUID SPEED_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e01");
    private static final UUID HEALTH_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e02");
    private static final UUID RANGE_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e03");
    private static final UUID KB_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e04");
    private static final String TAG_ROLLED = "zombieai_rolled_v2";

    private ZombieAIEvents() {}

    // ------------------------------------------------------------ entity join

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (!event.getLevel().isClientSide()) {
            SoundRedirect.onEntityJoin(entity);   // new Zombie Awareness sound? (gunshots, mining...)
        }
        if (!ZombieScale.applies(entity) || !(entity instanceof Mob mob)) return;

        if (!event.getLevel().isClientSide()) {
            stripForeignSpeedBoost(mob);
            removeCrawlLeftovers(mob);
            rollIfNeeded(mob);
            installGoals(mob);
            refreshFollowRange(mob);
            AttributeInstance kb = mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE);   // also stops explosion push
            if (kb != null && kb.getModifier(KB_UUID) == null) {
                kb.addTransientModifier(new AttributeModifier(KB_UUID, "zombieai no knockback", 1.0,
                        AttributeModifier.Operation.ADDITION));
            }
        }
        // Both sides: re-evaluate the hitbox so EntityEvent.Size applies the UUID-derived scale.
        mob.refreshDimensions();
    }

    /** Zombies saved by the old version (crawling / felled by a leg shot): the crawl state is wiped. */
    private static void removeCrawlLeftovers(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        data.remove("zombieai_crippled");
        data.remove("zombieai_boxed");
        if (mob.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {
            mob.setPose(net.minecraft.world.entity.Pose.STANDING);
        }
    }

    // ------------------------------------------------------ random attributes

    /** Zombie Awareness adds its own random speed bonus to zombies; it would stack on our distribution. */
    private static void stripForeignSpeedBoost(Mob mob) {
        if (!ZombieAIConfig.STRIP_ZA_SPEED_BOOST.get()) return;
        AttributeInstance inst = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (inst == null) return;
        for (AttributeModifier m : new ArrayList<>(inst.getModifiers())) {
            if ("ZA speed boost".equals(m.getName())) {
                inst.removeModifier(m);
            }
        }
    }

    private static void rollIfNeeded(Mob mob) {
        CompoundTag data = mob.getPersistentData();   // saved with the entity -> no reroll after reload
        if (data.getBoolean(TAG_ROLLED)) return;

        RandomSource r = mob.getRandom();
        double speed = rollSpeed(r, ZombieScale.isTall(mob));
        double health = rollHealth(r);

        // MULTIPLY_TOTAL multiplies the final value, so "1.5x" really means 1.5x vanilla
        // (including baby-zombie / leader bonuses already applied).
        setModifier(mob, Attributes.MOVEMENT_SPEED, SPEED_UUID, "zombieai speed", speed - 1.0);
        setModifier(mob, Attributes.MAX_HEALTH, HEALTH_UUID, "zombieai health", health - 1.0);
        mob.setHealth(mob.getMaxHealth());

        data.putBoolean(TAG_ROLLED, true);
    }

    private static void setModifier(Mob mob, net.minecraft.world.entity.ai.attributes.Attribute attr,
                                UUID id, String name, double amount) {
        AttributeInstance inst = mob.getAttribute(attr);
        if (inst != null) {
            inst.removeModifier(id);   // replace, never stack duplicates (also upgrades v1 zombies once)
            inst.addPermanentModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    static double rollSpeed(RandomSource r, boolean tall) {
        // Tall zombies (>2 blocks, ~5%) are always faster than any normal zombie (normal max is 2.0x).
        if (tall) return 2.1 + r.nextDouble() * 0.4;              // 2.1 - 2.5x
        double roll = r.nextDouble();
        if (roll < 0.50) return 1.5;                              // 50%
        if (roll < 0.70) return 1.2 + r.nextDouble() * 0.2;       // 20%: 1.2-1.4
        if (roll < 0.85) return 1.6 + r.nextDouble() * 0.4;       // 15%: 1.6-2.0
        if (roll < 0.95) return 1.05 + r.nextDouble() * 0.10;     // 10%: 1.05-1.15
        return 0.75 + r.nextDouble() * 0.20;                      //  5%: 0.75-0.95
    }

    static double rollHealth(RandomSource r) {
        double roll = r.nextDouble();
        if (roll < 0.50) return 1.0;   // 50%
        if (roll < 0.75) return 1.5;   // 25%
        if (roll < 0.90) return 2.0;   // 15%
        if (roll < 0.98) return 3.0;   //  8%
        return 4.0;                    //  2%
    }

    // --------------------------------------------------------------- AI hooks

    private static void installGoals(Mob mob) {
        boolean installed = mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(w -> w.getGoal() instanceof InvestigateSoundGoal);
        if (installed) return;

        // Remove vanilla goals that track players regardless of walls:
        //  priority 1 = HurtByTargetGoal, priority 2 = NearestAttackableTargetGoal<Player>.
        // Villager/golem/turtle goals (priority 3 and 5) are left intact.
        mob.targetSelector.getAvailableGoals().removeIf(w ->
                (w.getPriority() == 1 && w.getGoal() instanceof HurtByTargetGoal)
                        || (w.getPriority() == 2 && w.getGoal() instanceof NearestAttackableTargetGoal<?>));

        PerceptionGoal perception = new PerceptionGoal(mob);
        mob.targetSelector.addGoal(1, perception);
        mob.goalSelector.addGoal(0, new ScreamGoal(mob, perception));
        mob.goalSelector.addGoal(0, new StaggerGoal(mob));   // headshot stagger / fall: holds the zombie
        if (ZombieScale.canSwim(mob)) {
            mob.goalSelector.addGoal(0, new SwimGoal(mob));               // ~60% of the zombies swim
        }
        mob.goalSelector.addGoal(3, new InvestigateSoundGoal(mob, perception));
        mob.goalSelector.addGoal(4, new SearchAreaGoal(mob, perception));   // wander around the sound for 30s
        mob.goalSelector.addGoal(2, new StackClimbGoal(mob, perception)); // no flags: climb on other zombies
        mob.goalSelector.addGoal(2, new UnstickGoal(mob, perception));    // no flags: direct walk when pathing fails
        mob.goalSelector.addGoal(2, new RageBreakGoal(mob, perception));  // no flags: enraged zombies break blocks
        mob.goalSelector.addGoal(2, new WallHopGoal(mob, perception));   // no flags: runs beside chase/investigate
        mob.goalSelector.addGoal(1, new DormantGoal(mob, perception));
    }

    /**
     * Pathfinding range is limited by FOLLOW_RANGE (35 by default). If configured distances are
     * larger, raise it with a transient (non-saved) modifier so zombies can actually path that far.
     */
    public static void refreshFollowRange(Mob mob) {
        refreshFollowRange(mob, 0.0);
    }

    /** @param extraNeeded follow range needed right now to path to a far sound (0 = none) */
    public static void refreshFollowRange(Mob mob, double extraNeeded) {
        AttributeInstance inst = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (inst == null) return;
        AttributeModifier existing = inst.getModifier(RANGE_UUID);
        double current = inst.getValue() - (existing != null ? existing.getAmount() : 0.0);
        double needed = Math.max(ZombieAIConfig.sight(),
                ZombieAIConfig.hearing() + ZombieAIConfig.INVESTIGATE_RADIUS.get());
        if (ZombieAIConfig.BLOOD_SMELL_ENABLED.get()) {
            needed = Math.max(needed, ZombieAIConfig.BLOOD_SMELL_RANGE.get() * 0.6);   // typical blood scent reach
        }
        needed += 2.0;
        needed = Math.max(needed, extraNeeded);
        double add = Math.max(0.0, needed - current);

        if (existing != null && Math.abs(existing.getAmount() - add) < 0.01) return;
        if (existing != null) inst.removeModifier(RANGE_UUID);
        if (add > 0.0) {
            inst.addTransientModifier(new AttributeModifier(RANGE_UUID, "zombieai range", add,
                    AttributeModifier.Operation.ADDITION));
        }
    }

    /** Applies current config to every already-loaded zombie/husk (used by commands). */
    public static void refreshAll(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (ZombieScale.applies(e) && e instanceof Mob mob) {
                    refreshFollowRange(mob);
                }
            }
        }
    }

    // ------------------------------------------------------------ hitbox size

    /** Server AND client (when the mod is installed there): scale hitbox + eye height. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)   // last word, also over other crawl mods
    public static void onSize(EntityEvent.Size event) {
        Entity e = event.getEntity();
        if (!ZombieScale.applies(e)) return;
        float s = ZombieScale.of(e);
        event.setNewSize(event.getNewSize().scale(s));
        event.setNewEyeHeight(event.getNewEyeHeight() * s);
    }

    // -------------------------------------------------------- misc / commands

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            HearingManager.refresh(server);
            MovementNoise.refresh(server);
            BloodSense.refresh(server);
            ShoutGroan.tick(server);
            SneakScare.tick(server);
            RadioSense.refresh(server);      // speakers / radios that are playing right now
            SoundBroadcaster.tick(server);   // voice + footsteps + radios pushed to zombies in range
            SoundRedirect.tick(server);      // newest Zombie Awareness sound wins
        }
    }

    /** Zombies / husks take no knockback. */
    @SubscribeEvent
    public static void onKnockBack(net.minecraftforge.event.entity.living.LivingKnockBackEvent event) {
        if (ZombieScale.applies(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Zombies never turn into drowned. */
    @SubscribeEvent
    public static void onConvert(net.minecraftforge.event.entity.living.LivingConversionEvent.Pre event) {
        if (ZombieScale.applies(event.getEntity()) && event.getOutcome() == net.minecraft.world.entity.EntityType.DROWNED) {
            event.setCanceled(true);
        }
    }

    /** Zombies never ride boats, minecarts, animals, modded furniture/seats (anything using startRiding). */
    @SubscribeEvent
    public static void onMount(net.minecraftforge.event.entity.EntityMountEvent event) {
        if (event.isMounting() && ZombieScale.applies(event.getEntityMounting())) {
            event.setCanceled(true);
        }
    }

    /**
     * Where the hit landed decides two things: the reaction (upper body knocked around) and the damage (head-only
     * health: only head hits hurt). Runs LAST (after PixelGore, which needs the real damage to carve the wound; it may even set a lethal amount that is cancelled here for body hits).
     */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onHurtReaction(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !ZombieScale.applies(mob) || mob.level().isClientSide()) return;
        float original = event.getAmount();
        HitReaction.Hit hit = HitReaction.locate(mob, event.getSource());
        HitReaction.react(mob, hit, original);          // the knock animation plays for body hits too
        HeadHealth.filter(event, mob, hit);             // body hits do no damage
        HeadStagger.note(mob, hit);                     // a head hit that is survived (LivingDamageEvent) staggers / drops it
        if (ZombieAIConfig.HIT_DEBUG.get() && event.getSource().getEntity() instanceof ServerPlayer sp) {
            net.minecraft.world.damagesource.DamageSource ds = event.getSource();
            sp.sendSystemMessage(net.minecraft.network.chat.Component.literal("[zombieai] type=" + ds.getMsgId()
                    + " direct=" + (ds.getDirectEntity() == null ? "none" : ds.getDirectEntity().getClass().getSimpleName())
                    + " zone=" + (hit == null ? "NO PLACE (counted as head)" : String.format("h=%.2f %s", hit.h(), hit.head(mob) ? "HEAD" : "BODY"))
                    + " dmg " + original + " -> " + event.getAmount()));
        }
        PerceptionGoal g = PerceptionGoal.of(mob);
        if (g != null) {
            g.addAggression(event.getAmount());   // aggression meter (only real damage counts)
        }
    }

    /** Any damage from a player (melee, arrow, gun, explosion...) starts the grudge / first-hit scream. */
    @SubscribeEvent
    public static void onHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !ZombieScale.applies(mob)) return;
        if (!(mob.level() instanceof ServerLevel level)) return;
        if (!(event.getSource().getEntity() instanceof net.minecraft.world.entity.player.Player player)) return;
        PerceptionGoal g = PerceptionGoal.of(mob);
        if (g != null) {
            g.onHurtByPlayer(level, player);
        }
    }

    /** Killed mid scream: the scream sound stops at once. */
    @SubscribeEvent
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !ZombieScale.applies(mob)) return;
        PerceptionGoal g = PerceptionGoal.of(mob);
        if (g != null) {
            g.cancelScream();
        }
    }

    /** The scream shiver uses vanilla freezing: it must not hurt the zombie. */
    @SubscribeEvent
    public static void onAttackedWhileScreaming(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !ZombieScale.applies(mob)) return;
        if (!event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FREEZING)) return;
        PerceptionGoal g = PerceptionGoal.of(mob);
        if (g != null && g.isScreaming()) {
            event.setCanceled(true);
        }
    }

    /** Per-tick body upkeep: water speed, and leftovers of the removed crawl system. */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !ZombieScale.applies(mob)) return;
        ZombieWater.tick(mob);
        BodyHeal.tick(mob);
        if (mob.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {   // there is no crawl: never lying down
            mob.setPose(net.minecraft.world.entity.Pose.STANDING);
            mob.refreshDimensions();
        }
    }

    // ------------------------------------------------------------------ bottles

    /** Bottles stack up to 3 (checked a few times a second). */
    @SubscribeEvent
    public static void onPlayerTickBottles(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END
                && event.player instanceof net.minecraft.server.level.ServerPlayer sp && sp.tickCount % 4 == 0) {
            Bottles.enforceStackLimit(sp);
        }
    }

    /** A bottle block broken in any mode makes the glass noise. */
    @SubscribeEvent
    public static void onBottleBlockBroken(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && Bottles.isBottleBlock(event.getState())) {
            NoiseEmitter.emit(level, net.minecraft.world.phys.Vec3.atCenterOf(event.getPos()),
                    ZombieAIConfig.BOTTLE_NOISE_RADIUS.get(), NoiseKind.GUNSHOT);
        }
    }

    // ------------------------------------------------------------------ door bashing (KickShatter)

    /** A door bash sound next to a player (the kick) calls the zombies around. */
    @SubscribeEvent
    public static void onDoorBashSound(net.minecraftforge.event.PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSound() == null) return;
        net.minecraft.resources.ResourceLocation id = event.getSound().value().getLocation();
        if (!ZombieAIConfig.DOOR_BASH_SOUNDS.get().contains(id.toString())) return;
        net.minecraft.world.phys.Vec3 pos = event.getPosition();
        if (level.getNearestPlayer(pos.x, pos.y, pos.z, 8.0, false) == null) return;   // made by a player, not by a zombie alone
        NoiseEmitter.emit(level, pos, ZombieAIConfig.DOOR_BASH_NOISE_RADIUS.get(), NoiseKind.GUNSHOT);
    }

    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MovementNoise.markJump(player);
        }
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        VoiceCalibration.load();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HearingManager.forget(event.getEntity().getUUID());
        MovementNoise.forget(event.getEntity().getUUID());
        BloodSense.forget(event.getEntity().getUUID());
        ShoutGroan.forget(event.getEntity().getUUID());
        SneakScare.forget(event.getEntity().getUUID());
        RadioSense.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        ZombieAICommand.register(event.getDispatcher());
        ZombieAICommand.registerVoice(event.getDispatcher());
    }
}
