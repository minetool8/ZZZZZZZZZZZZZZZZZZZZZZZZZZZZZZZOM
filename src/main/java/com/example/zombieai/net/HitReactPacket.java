package com.example.zombieai.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: a zombie was hit somewhere; the client plays the matching body animation. */
public class HitReactPacket {
    public static final int KIND_RECOIL = 0;     // upper body knocked around (head / shoulder / torso hit)
    public static final int KIND_SCREAM = 1;     // pitchBack = ticks before the scream, rollRight = total ticks, twistBack = ticks after it
    public static final int KIND_STAGGER = 2;    // pitchBack = hit direction toward the zombie's right, rollRight = along its facing

    public final int entityId;
    public final int kind;
    public final float pitchBack;   // degrees, upper body leaning backwards
    public final float rollRight;   // degrees, upper body leaning to the zombie's right
    public final float twistBack;   // degrees, right shoulder going backwards
    public final float h, lateral, force;   // STAGGER: where on the body the hit landed (0 feet .. 1 head), how far off the centre line, how hard (damage)

    public HitReactPacket(int entityId, int kind, float pitchBack, float rollRight, float twistBack) {
        this(entityId, kind, pitchBack, rollRight, twistBack, 0.0F, 0.0F, 0.0F);
    }

    public HitReactPacket(int entityId, int kind, float pitchBack, float rollRight, float twistBack, float h, float lateral, float force) {
        this.h = h; this.lateral = lateral; this.force = force;
        this.entityId = entityId;
        this.kind = kind;
        this.pitchBack = pitchBack;
        this.rollRight = rollRight;
        this.twistBack = twistBack;
    }

    public static void encode(HitReactPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeByte(p.kind);
        buf.writeFloat(p.pitchBack);
        buf.writeFloat(p.rollRight);
        buf.writeFloat(p.twistBack);
        buf.writeFloat(p.h);
        buf.writeFloat(p.lateral);
        buf.writeFloat(p.force);
    }

    public static HitReactPacket decode(FriendlyByteBuf buf) {
        return new HitReactPacket(buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(HitReactPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.example.zombieai.client.HitReactClient.accept(p)));
        ctx.get().setPacketHandled(true);
    }
}
