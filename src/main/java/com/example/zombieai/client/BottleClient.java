package com.example.zombieai.client;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.ai.Bottles;
import com.example.zombieai.net.BottleActionPacket;
import com.example.zombieai.net.ZombieNet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Bottles are all about the LEFT click (in every game mode, adventure included):
 *  - shift + left click with a bottle in hand, on a block: place it;
 *  - left click on a bottle block: pick it up;
 *  - left click with a bottle in hand: throw it like a snowball.
 * The game never sends these clicks in adventure mode, so they are caught here and sent as our own packet.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID, value = Dist.CLIENT)
public class BottleClient {
    @SubscribeEvent
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        ItemStack held = mc.player.getMainHandItem();
        boolean holding = Bottles.isBottleItem(held);
        BlockHitResult block = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
        boolean onBottle = block != null && Bottles.isBottleBlock(mc.level.getBlockState(block.getBlockPos()));

        int action;
        BlockPos pos = BlockPos.ZERO;
        Direction face = Direction.UP;
        Vec3 hit = Vec3.ZERO;
        if (holding && mc.player.isShiftKeyDown() && block != null) {
            action = BottleActionPacket.PLACE;
            pos = block.getBlockPos();
            face = block.getDirection();
            hit = block.getLocation();
        } else if (onBottle) {
            action = BottleActionPacket.PICKUP;
            pos = block.getBlockPos();
            face = block.getDirection();
            hit = block.getLocation();
        } else if (holding) {
            action = BottleActionPacket.THROW;
        } else {
            return;
        }
        event.setCanceled(true);
        mc.player.swing(InteractionHand.MAIN_HAND);
        ZombieNet.CHANNEL.sendToServer(new BottleActionPacket(action, pos, face, hit));
    }
}
