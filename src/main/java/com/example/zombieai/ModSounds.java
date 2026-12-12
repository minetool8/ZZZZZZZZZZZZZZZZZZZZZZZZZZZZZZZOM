package com.example.zombieai;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

/** Custom sounds. The audio files are assets/zombieai/sounds/scream_*.ogg (see sounds.json). */
public final class ModSounds {
    private ModSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ZombieAIMod.MODID);

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ZombieAIMod.MODID, name)));
    }

    public static final RegistryObject<SoundEvent> SCREAM_ZOMBIE = reg("scream_zombie");
    public static final RegistryObject<SoundEvent> SCREAM_DEMON = reg("scream_demon");
    public static final RegistryObject<SoundEvent> SCREAM_COD = reg("scream_cod");

    /** A zombie that falls to the ground (headshot fall): one of five body-fall sounds, see sounds.json. */
    public static final RegistryObject<SoundEvent> BODY_FALL = reg("body_fall");

    /** The three screams; one is chosen at random per scream (or all at once, see config). */
    public static final List<RegistryObject<SoundEvent>> SCREAMS = List.of(SCREAM_ZOMBIE, SCREAM_DEMON, SCREAM_COD);

    /**
     * Short zombie growls for the sneak scare. Each one is an alias (sounds.json) of a vanilla zombie-type sound, so
     * cutting one off never cuts the real vanilla zombie sounds.
     */
    public static final List<RegistryObject<SoundEvent>> SNEAK_GROWLS = List.of(
            reg("sneak_growl_zombie"), reg("sneak_growl_husk"), reg("sneak_growl_drowned"),
            reg("sneak_growl_villager"), reg("sneak_growl_piglin"), reg("sneak_growl_hurt"),
            reg("sneak_growl_zoglin"));

    /** Length of each scream in ticks (same order as SCREAMS). */
    public static final int[] SCREAM_LENGTH_TICKS = {94, 69, 76};
}
