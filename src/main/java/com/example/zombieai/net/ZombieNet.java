package com.example.zombieai.net;

import com.example.zombieai.ZombieAIMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The mod's one network channel. Clients without the mod still connect (the animation just is not shown). */
public final class ZombieNet {
    private ZombieNet() {}

    private static final String PROTOCOL = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ZombieAIMod.MODID, "hit"), () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));

    private static boolean done;

    public static void init() {
        if (done) return;
        done = true;
        CHANNEL.registerMessage(0, HitReactPacket.class, HitReactPacket::encode, HitReactPacket::decode, HitReactPacket::handle);
        CHANNEL.registerMessage(1, BottleActionPacket.class, BottleActionPacket::encode, BottleActionPacket::decode, BottleActionPacket::handle);
        CHANNEL.registerMessage(2, RisePacket.class, RisePacket::encode, RisePacket::decode, RisePacket::handle);
        CHANNEL.registerMessage(3, FakeDeathPacket.class, FakeDeathPacket::encode, FakeDeathPacket::decode, FakeDeathPacket::handle);
    }

    public static void sendToTracking(Entity e, HitReactPacket p) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), p);
    }
}
