package com.example.zombieai.client;

import com.example.zombieai.ModEntities;
import com.example.zombieai.ZombieAIMod;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The thrown bottle is drawn 2.5 times as big as a thrown item normally is. */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ClientEntityRenderers {
    @SubscribeEvent
    public static void onRegister(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.THROWN_BOTTLE.get(), ctx -> new ThrownItemRenderer<>(ctx, 2.5F, false));
    }
}
