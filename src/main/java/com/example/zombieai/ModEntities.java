package com.example.zombieai;

import com.example.zombieai.entity.ThrownBottle;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {
    private ModEntities() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ZombieAIMod.MODID);

    public static final RegistryObject<EntityType<ThrownBottle>> THROWN_BOTTLE = ENTITIES.register("thrown_bottle",
            () -> EntityType.Builder.<ThrownBottle>of(ThrownBottle::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build("thrown_bottle"));
}
