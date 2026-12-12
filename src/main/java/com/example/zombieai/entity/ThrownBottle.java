package com.example.zombieai.entity;

import com.example.zombieai.ModEntities;
import com.example.zombieai.ai.Bottles;
import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** A thrown bottle: flies like a snowball (speed and gravity from the config), shows the bottle, breaks where it lands. */
public class ThrownBottle extends ThrowableItemProjectile {
    public ThrownBottle(EntityType<? extends ThrownBottle> type, Level level) {
        super(type, level);
    }

    public ThrownBottle(Level level, LivingEntity owner) {
        super(ModEntities.THROWN_BOTTLE.get(), owner, level);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.GLASS_BOTTLE;
    }

    @Override
    protected float getGravity() {
        return ZombieAIConfig.BOTTLE_GRAVITY.get().floatValue();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (this.level() instanceof ServerLevel level) {
            Bottles.shatter(level, result.getLocation(), this.getItem());
            this.discard();
        }
    }
}
