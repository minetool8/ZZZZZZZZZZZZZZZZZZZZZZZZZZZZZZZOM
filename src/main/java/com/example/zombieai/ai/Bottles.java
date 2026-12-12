package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import com.example.zombieai.entity.ThrownBottle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * ConquestReforged's glass bottles: broken and picked up in any game mode (adventure too), thrown like snowballs,
 * and when one breaks the zombies around hear the glass.
 */
public final class Bottles {
    private Bottles() {}

    public static final String THROWN_KEY = "zombieai_bottle";

    /** In the config list, or any ConquestReforged block / item with "bottle" in its name (variants included). */
    public static boolean listed(ResourceLocation id) {
        if (id == null || !ZombieAIConfig.BOTTLES_ENABLED.get()) return false;
        return ZombieAIConfig.BOTTLE_BLOCKS.get().contains(id.toString())
                || (id.getNamespace().equals("conquest") && id.getPath().contains("bottle") && !id.getPath().contains("sedge"));
    }

    public static boolean isBottleBlock(BlockState s) {
        return listed(ForgeRegistries.BLOCKS.getKey(s.getBlock()));
    }

    public static boolean isBottleItem(ItemStack s) {
        return !s.isEmpty() && listed(ForgeRegistries.ITEMS.getKey(s.getItem()));
    }

    /** Throws one bottle from the player's hand like a snowball (it even sounds like one). */
    public static void throwBottle(Player player, InteractionHand hand, ItemStack held) {
        if (!(player.level() instanceof ServerLevel level)) return;
        ItemStack shown = held.copy();
        shown.setCount(1);
        ThrownBottle ball = new ThrownBottle(level, player);
        ball.setItem(shown);   // flies as the bottle
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F,
                ZombieAIConfig.BOTTLE_THROW_SPEED.get().floatValue(), 1.0F);
        level.addFreshEntity(ball);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
                0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        player.swing(hand, true);
    }

    /** The bottle breaks at a point: glass sound, glass particles, and every zombie around hears it. */
    public static void shatter(ServerLevel level, Vec3 pos, ItemStack shown) {
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.4F,
                0.9F + level.getRandom().nextFloat() * 0.3F);
        if (!shown.isEmpty()) {
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, shown), pos.x, pos.y, pos.z, 16, 0.2, 0.2, 0.2, 0.15);
        }
        NoiseEmitter.emit(level, pos, ZombieAIConfig.BOTTLE_NOISE_RADIUS.get(), NoiseKind.GUNSHOT);
    }

    /** What the player's left click does: picks up / throws / places a bottle (checked here, the client only asks). */
    public static void handleAction(ServerPlayer player, int action, BlockPos pos, net.minecraft.core.Direction face, Vec3 hit) {
        ItemStack held = player.getMainHandItem();
        switch (action) {
            case com.example.zombieai.net.BottleActionPacket.PICKUP -> {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 49.0 && isBottleBlock(player.serverLevel().getBlockState(pos))) {
                    pickUp(player, pos);
                    player.swing(InteractionHand.MAIN_HAND, true);
                }
            }
            case com.example.zombieai.net.BottleActionPacket.THROW -> {
                if (isBottleItem(held) && !player.getCooldowns().isOnCooldown(held.getItem())) {
                    int cooldown = ZombieAIConfig.BOTTLE_COOLDOWN_SECONDS.get() * 20;
                    if (cooldown > 0) {   // one shared cooldown for every kind of bottle
                        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
                            if (listed(entry.getKey().location())) {
                                player.getCooldowns().addCooldown(entry.getValue(), cooldown);
                            }
                        }
                    }
                    throwBottle(player, InteractionHand.MAIN_HAND, held);
                }
            }
            case com.example.zombieai.net.BottleActionPacket.PLACE -> {
                if (isBottleItem(held) && held.getItem() instanceof net.minecraft.world.item.BlockItem bi
                        && player.distanceToSqr(hit) <= 49.0) {
                    net.minecraft.world.phys.BlockHitResult bhr = new net.minecraft.world.phys.BlockHitResult(hit, face, pos, false);
                    net.minecraft.world.InteractionResult r = bi.place(new net.minecraft.world.item.context.BlockPlaceContext(
                            player, InteractionHand.MAIN_HAND, held, bhr));
                    if (r.consumesAction()) {
                        player.swing(InteractionHand.MAIN_HAND, true);
                    }
                }
            }
            default -> { }
        }
    }

    /** The bottle block goes into the inventory (adventure mode too). */
    public static void pickUp(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        ItemStack stack = new ItemStack(state.getBlock().asItem());
        if (stack.isEmpty()) return;
        level.removeBlock(pos, false);
        level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.8F, 1.2F);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** Bottles stack up to bottleMaxStack: the excess of a bigger stack is split into other slots, or dropped. */
    public static void enforceStackLimit(ServerPlayer player) {
        int max = ZombieAIConfig.BOTTLE_MAX_STACK.get();
        net.minecraft.world.entity.player.Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (!isBottleItem(st) || st.getCount() <= max) continue;
            ItemStack rest = st.split(st.getCount() - max);
            for (int j = 0; j < inv.items.size() && !rest.isEmpty(); j++) {   // top up other stacks of the same bottle
                ItemStack o = inv.items.get(j);
                if (j != i && !o.isEmpty() && ItemStack.isSameItemSameTags(o, rest) && o.getCount() < max) {
                    int move = Math.min(max - o.getCount(), rest.getCount());
                    o.grow(move);
                    rest.shrink(move);
                }
            }
            for (int j = 0; j < inv.items.size() && !rest.isEmpty(); j++) {   // then empty slots
                if (inv.items.get(j).isEmpty()) {
                    inv.items.set(j, rest.split(Math.min(max, rest.getCount())));
                }
            }
            if (!rest.isEmpty()) {
                player.drop(rest, false);
            }
        }
    }
}
