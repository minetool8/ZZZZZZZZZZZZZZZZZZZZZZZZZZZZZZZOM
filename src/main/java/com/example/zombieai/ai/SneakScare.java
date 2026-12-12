package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.core.Holder;
import com.example.zombieai.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A zombie that does not see a player sneaking near it lets out a short zombie growl. EVERYONE close to the zombie hears it
 * (not only the sneaking player). It is cut off after a few ticks, so it is just a short scare.
 */
public final class SneakScare {
    private SneakScare() {}

    private static final class Pending {
        final List<UUID> listeners;
        final List<ResourceLocation> sounds;
        final int stopAt;
        Pending(List<UUID> listeners, List<ResourceLocation> sounds, int stopAt) {
            this.listeners = listeners;
            this.sounds = sounds;
            this.stopAt = stopAt;
        }
    }

    private static final Map<UUID, Integer> NEXT_ALLOWED = new HashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();

    public static void forget(UUID id) {
        NEXT_ALLOWED.remove(id);
        for (Pending p : PENDING) p.listeners.remove(id);
    }

    /** @return true when the scare was played (not on cooldown). */
    public static boolean scare(ServerPlayer player, Vec3 at) {
        MinecraftServer server = player.getServer();
        if (server == null) return false;
        int now = server.getTickCount();
        Integer next = NEXT_ALLOWED.get(player.getUUID());
        if (next != null && now < next) return false;
        NEXT_ALLOWED.put(player.getUUID(), now + ZombieAIConfig.SNEAK_SCARE_COOLDOWN_SECONDS.get() * 20);

        // Two different zombie growls at once (random pair, random pitch), cut off after a few ticks.
        List<SoundEvent> pool = new ArrayList<>();
        for (var g : ModSounds.SNEAK_GROWLS) pool.add(g.get());
        Collections.shuffle(pool, new java.util.Random(player.getRandom().nextLong()));
        List<SoundEvent> chosen = pool.subList(0, 2);
        List<ResourceLocation> names = new ArrayList<>();
        for (SoundEvent e : chosen) names.add(e.getLocation());

        List<UUID> listeners = new ArrayList<>();
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other.distanceToSqr(at.x, at.y, at.z) > 48.0 * 48.0) continue;   // everyone who could hear it
            for (SoundEvent e : chosen) {
                float pitch = 0.6F + player.getRandom().nextFloat() * 0.4F;
                // Holder.direct: the sound goes by name, not by registry number, so it can never turn into another sound.
                other.connection.send(new ClientboundSoundPacket(Holder.direct(e), SoundSource.HOSTILE,
                        at.x, at.y, at.z, 1.8F, pitch, player.getRandom().nextLong()));
            }
            listeners.add(other.getUUID());
        }
        int cut = Math.max(2, ZombieAIConfig.SNEAK_SCARE_CUT_TICKS.get() - 1 + player.getRandom().nextInt(4));
        PENDING.add(new Pending(listeners, names, now + cut));
        return true;
    }

    /** Cuts the roars off (once per server tick). */
    public static void tick(MinecraftServer server) {
        if (PENDING.isEmpty()) return;
        int now = server.getTickCount();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (now < p.stopAt) continue;
            it.remove();
            for (UUID id : p.listeners) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    for (ResourceLocation name : p.sounds) {
                        player.connection.send(new ClientboundStopSoundPacket(name, SoundSource.HOSTILE));
                    }
                }
            }
        }
    }
}
