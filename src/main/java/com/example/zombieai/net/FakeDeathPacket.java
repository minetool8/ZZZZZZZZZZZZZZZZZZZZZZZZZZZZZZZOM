package com.example.zombieai.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server -> client: the pose of the PixelGore ragdoll a fake-dead zombie lies in. type 0 = it falls now (carries the standing
 * pose as the reference, where its feet were, its yaw and scale), 1 = a new pose, 2 = it is no longer a ragdoll.
 * The pose is PixelGore's own encoding: per body part (slot = part ordinal * 7) the position relative to the centre * 4096
 * (x, y, z), then the rotation * 32767 (x, y, z, w).
 */
public class FakeDeathPacket {
    public static final int BEGIN = 0, UPDATE = 1, END = 2;

    public final int entityId, type;
    public final double cx, cy, cz;
    public final int mask;
    public final int[] data;
    public final double fx, fy, fz;
    public final float yaw, scale;

    public FakeDeathPacket(int entityId, int type, double cx, double cy, double cz, int mask, int[] data, double fx, double fy, double fz, float yaw, float scale) {
        this.entityId = entityId; this.type = type;
        this.cx = cx; this.cy = cy; this.cz = cz;
        this.mask = mask; this.data = data;
        this.fx = fx; this.fy = fy; this.fz = fz;
        this.yaw = yaw; this.scale = scale;
    }

    public static FakeDeathPacket end(int id) { return new FakeDeathPacket(id, END, 0, 0, 0, 0, new int[0], 0, 0, 0, 0, 1); }

    public static void encode(FakeDeathPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeByte(p.type);
        if (p.type == END) return;
        buf.writeDouble(p.cx); buf.writeDouble(p.cy); buf.writeDouble(p.cz);
        buf.writeInt(p.mask);
        buf.writeVarInt(p.data.length);
        for (int v : p.data) buf.writeInt(v);
        if (p.type == BEGIN) {
            buf.writeDouble(p.fx); buf.writeDouble(p.fy); buf.writeDouble(p.fz);
            buf.writeFloat(p.yaw); buf.writeFloat(p.scale);
        }
    }

    public static FakeDeathPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt(), type = buf.readByte();
        if (type == END) return end(id);
        double cx = buf.readDouble(), cy = buf.readDouble(), cz = buf.readDouble();
        int mask = buf.readInt();
        int n = buf.readVarInt();
        int[] d = new int[Math.min(n, 256)];
        for (int i = 0; i < n; i++) { int v = buf.readInt(); if (i < d.length) d[i] = v; }
        double fx = 0, fy = 0, fz = 0;
        float yaw = 0, scale = 1;
        if (type == BEGIN) {
            fx = buf.readDouble(); fy = buf.readDouble(); fz = buf.readDouble();
            yaw = buf.readFloat(); scale = buf.readFloat();
        }
        return new FakeDeathPacket(id, type, cx, cy, cz, mask, d, fx, fy, fz, yaw, scale);
    }

    public static void handle(FakeDeathPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.example.zombieai.client.FakeDeathClient.accept(p)));
        ctx.get().setPacketHandled(true);
    }
}
