package com.example.zombieai.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: this zombie lies on the ground and gets up now; the client plays the rise pose. */
public class RisePacket {
    public final int entityId;
    public final int ticks;
    public final int variant;
    /** Degrees the body starts turned onto its side about its long axis (a corpse that lay on its side), 0 = flat. */
    public final float roll;
    /** Seed of the procedural get-up (each zombie gets up in its own way). */
    public final int seed;
    /** Where the limbs were when the corpse fell (the procedural get-up starts from them), or null. */
    public final float[] limbs;
    /** True when the get-up starts from the zombie's own live body (a crawler, a headshot fall): the first ticks fade in from the pose it is drawn in. */
    public final boolean live;
    /** Where the zombie is drawn from the first frame and the yaw it is drawn with (so the client's own smoothing of position / rotation cannot slide or spin it); NaN = not given. */
    public final double ox, oy, oz;
    public final float yaw;

    public RisePacket(int entityId, int ticks, int variant) {
        this(entityId, ticks, variant, 0.0F);
    }

    public RisePacket(int entityId, int ticks, int variant, float roll) {
        this(entityId, ticks, variant, roll, 0);
    }

    public RisePacket(int entityId, int ticks, int variant, float roll, int seed) {
        this(entityId, ticks, variant, roll, seed, null);
    }

    public RisePacket(int entityId, int ticks, int variant, float roll, int seed, float[] limbs) {
        this(entityId, ticks, variant, roll, seed, limbs, false);
    }

    public RisePacket(int entityId, int ticks, int variant, float roll, int seed, float[] limbs, boolean live) {
        this(entityId, ticks, variant, roll, seed, limbs, live, Double.NaN, 0.0, 0.0, 0.0F);
    }

    public RisePacket(int entityId, int ticks, int variant, float roll, int seed, float[] limbs, boolean live, double ox, double oy, double oz, float yaw) {
        this.ox = ox; this.oy = oy; this.oz = oz; this.yaw = yaw;
        this.live = live;
        this.limbs = limbs;
        this.seed = seed;
        this.entityId = entityId;
        this.ticks = ticks;
        this.variant = variant;
        this.roll = roll;
    }

    public static void encode(RisePacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeVarInt(p.ticks);
        buf.writeByte(p.variant);
        buf.writeByte(Math.max(-127, Math.min(127, Math.round(p.roll / 2.0F))));   // 2 degree steps (up to 254: a body rolled over)
        buf.writeInt(p.seed);
        int n = p.limbs == null ? 0 : p.limbs.length;
        buf.writeByte(n);
        for (int i = 0; i < n; i++) buf.writeByte(Math.max(-127, Math.min(127, Math.round(p.limbs[i] / 2.0F))));   // 2 degree steps
        buf.writeBoolean(p.live);
        boolean has = !Double.isNaN(p.ox);
        buf.writeBoolean(has);
        if (has) { buf.writeDouble(p.ox); buf.writeDouble(p.oy); buf.writeDouble(p.oz); buf.writeFloat(p.yaw); }
    }

    public static RisePacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt(), ticks = buf.readVarInt();
        int variant = buf.readByte(), roll = buf.readByte() * 2, seed = buf.readInt();
        int n = buf.readByte();
        float[] limbs = null;
        if (n > 0) {
            limbs = new float[n];
            for (int i = 0; i < n; i++) limbs[i] = buf.readByte() * 2.0F;
        }
        boolean live = buf.readBoolean();
        if (buf.readBoolean()) return new RisePacket(id, ticks, variant, roll, seed, limbs, live, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
        return new RisePacket(id, ticks, variant, roll, seed, limbs, live);
    }

    public static void handle(RisePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.example.zombieai.client.RiseClient.accept(p)));
        ctx.get().setPacketHandled(true);
    }
}
