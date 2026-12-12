package com.example.zombieai.net;

import com.example.zombieai.ai.Bottles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: a left click about bottles (the game itself never sends these in adventure mode). */
public class BottleActionPacket {
    public static final int PICKUP = 0;   // left click on a bottle block
    public static final int THROW = 1;    // left click with a bottle in hand
    public static final int PLACE = 2;    // shift + left click with a bottle in hand, on a block

    public final int action;
    public final BlockPos pos;
    public final Direction face;
    public final Vec3 hit;

    public BottleActionPacket(int action, BlockPos pos, Direction face, Vec3 hit) {
        this.action = action;
        this.pos = pos;
        this.face = face;
        this.hit = hit;
    }

    public static void encode(BottleActionPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.action);
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.face);
        buf.writeDouble(p.hit.x);
        buf.writeDouble(p.hit.y);
        buf.writeDouble(p.hit.z);
    }

    public static BottleActionPacket decode(FriendlyByteBuf buf) {
        return new BottleActionPacket(buf.readByte(), buf.readBlockPos(), buf.readEnum(Direction.class),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
    }

    public static void handle(BottleActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                Bottles.handleAction(sender, p.action, p.pos, p.face, p.hit);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
