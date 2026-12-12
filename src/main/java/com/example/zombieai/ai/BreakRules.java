package com.example.zombieai.ai;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

/** The only blocks a zombie ever breaks: doors (modded ones too) and glass. Everything else stays. */
public final class BreakRules {
    private BreakRules() {}

    public static boolean isDoor(BlockState s) {
        if (s.is(BlockTags.TRAPDOORS)) return false;
        if (s.is(BlockTags.DOORS) || s.getBlock() instanceof DoorBlock) return true;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        if (id == null) return false;
        String p = id.getPath();
        return !p.contains("trapdoor") && (p.equals("door") || p.endsWith("_door") || p.contains("_door_"));
    }

    public static boolean isGlass(BlockState s) {
        if (s.is(Tags.Blocks.GLASS) || s.is(Tags.Blocks.GLASS_PANES)) return true;
        Block b = s.getBlock();
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
        if (id == null) return false;
        String p = id.getPath();
        return (p.contains("glass") && !p.contains("bottle")) || p.endsWith("_pane") || p.contains("window");
    }

    public static boolean isBreakable(BlockState s) {
        return !s.isAir() && (isDoor(s) || isGlass(s));
    }
}
