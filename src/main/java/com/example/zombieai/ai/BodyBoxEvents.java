package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server side of "the hitbox follows the animated body":
 *  - a zombie that is getting up is no longer invulnerable: only a hit on its (animated) head gets through;
 *  - its hurt timers keep running while its tick is cancelled, so it can be shot again at once;
 *  - the normal hitbox comes back when it dies.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class BodyBoxEvents {
    private BodyBoxEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        if (!mob.getPersistentData().getBoolean("zombieai_rising")) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;   // /kill, void
        HitReaction.Hit hit = HitReaction.locate(mob, event.getSource());
        if (hit == null || !hit.head(mob)) event.setCanceled(true);                  // body hits, fire...: nothing while it rises
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!event.isCanceled() || !(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        if (BodyBox.bodyOf(mob) == null) return;
        if (mob.invulnerableTime > 0) mob.invulnerableTime--;   // aiStep would do this; the tick is cancelled
        if (mob.hurtTime > 0) mob.hurtTime--;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob) BodyBox.clear(mob);
    }
}
