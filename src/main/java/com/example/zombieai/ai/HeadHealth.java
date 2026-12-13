package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/**
 * Head-only health. The zombie's whole health pool lives in its head:
 *  - a hit that lands on the head does its damage as usual;
 *  - a hit on the body (torso, arms, legs) does NO damage: shoot the body to pieces, the zombie only dies when
 *    the head has taken all of its health;
 *  - damage with no place on the body (fire, explosions, drowning, falling, /kill, void...) counts as a head hit,
 *    so zombies still burn and drown (config: nonLocationalDamageHitsHead).
 * Where a hit landed comes from {@link HitReaction#locate}.
 */
public final class HeadHealth {
    private HeadHealth() {}

    /** Hitbox-height fraction where the head begins. */
    public static double headStart(Mob mob) {
        return mob.isBaby() ? 0.62 : ZombieAIConfig.HEAD_START_FRACTION.get();
    }

    /**
     * Changes the damage of the event according to where it landed.
     * @param hit where it landed, or null when the damage has no place on the body
     */
    /** A body hit may add up to a fake death (physics ragdoll, same entity). Always false: the hit is then judged as usual. */
    private static boolean fakeDeathHit(Mob mob, LivingHurtEvent event, HitReaction.Hit hit, float amount) {
        FakeDeath.onBodyHit(mob, event, hit, amount);
        return false;
    }

    public static void filter(LivingHurtEvent event, Mob mob, HitReaction.Hit hit) {
        if (!ZombieAIConfig.HEAD_HEALTH_ENABLED.get()) return;
        float amount = event.getAmount();
        if (amount <= 0.0F) return;

        // PixelGore's bleed-out is plain generic damage with no attacker: it belongs to the body, not the head.
        if (BodyHeal.PIXELGORE && hit == null && event.getSource().getEntity() == null
                && event.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC)) {
            event.setAmount(0.0F);
            return;
        }
        boolean head = hit == null ? ZombieAIConfig.NON_LOCATIONAL_HITS_HEAD.get() : hit.head(mob);
        // Undread zombies: a weapon hit by a living attacker whose place on the body could not be worked out (a gun
        // bullet, a modded weapon) is NOT a headshot. Only fire, explosions, drowning, falls, /kill etc. still count as head.
        if (head && hit == null && UndreadEvents.isUndread(mob)
                && event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_DROWNING)
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
            head = false;
        }
        UndreadEvents.trace(mob, event, hit, head, amount);
        if (head) {
            UndreadEvents.noteHeadHit(mob);   // a death caused by this is permanent
            event.setAmount((float) (amount * ZombieAIConfig.HEAD_DAMAGE_MULTIPLIER.get()));
        } else if (fakeDeathHit(mob, event, hit, amount) || !UndreadEvents.bodyHit(mob, event, amount)) {
            event.setAmount(0.0F);
            // The hit already started the 20-tick hurt cooldown. A body hit must not make the head hit that follows
            // a moment later count for less, so the cooldown is cleared again.
            mob.invulnerableTime = 0;
        }
    }
}
