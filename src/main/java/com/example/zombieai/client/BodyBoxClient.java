package com.example.zombieai.client;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.ai.BodyBox;
import com.example.zombieai.ai.RiseMath;
import com.example.zombieai.ai.ZombieScale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client side of "the hitbox follows the animated body". The crosshair / melee targeting and client-side bullet traces
 * use the client entity's hitbox, so it is set from the same pose (and the same clock) as the server's.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID, value = Dist.CLIENT)
public final class BodyBoxClient {
    private BodyBoxClient() {}

    private static final Set<Mob> BOXED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final int FALL_KNOCK_TICKS = 8;   // like the server: the push of the hit is over, then the box becomes the body

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { BOXED.clear(); return; }
        java.util.Set<Integer> ids = RiseClient.ids();
        if (ids.isEmpty() && BOXED.isEmpty()) return;   // nothing plays: no scan of the level's entities at all
        for (int id : ids) {
            Entity e = mc.level.getEntity(id);
            if (!(e instanceof Mob mob) || !ZombieScale.applies(mob)) continue;
            RiseClient.Time tm = RiseClient.time(mob, 0.0F);
            boolean on = tm != null && !(RiseMath.isFall(tm.variant) && tm.t < FALL_KNOCK_TICKS) && !mob.isDeadOrDying();
            if (on) {
                BodyBox.apply(mob, tm.variant, tm.t, tm.moved, tm.roll, tm.seed, tm.limbs);
                BOXED.add(mob);
            } else if (BOXED.remove(mob)) {
                BodyBox.clear(mob);
            }
        }
        if (!BOXED.isEmpty()) {   // poses that ended: the ordinary hitbox is back
            java.util.Iterator<Mob> it = BOXED.iterator();
            while (it.hasNext()) {
                Mob m = it.next();
                if (m.isRemoved() || !ids.contains(m.getId())) {
                    it.remove();
                    if (!m.isRemoved()) BodyBox.clear(m);
                }
            }
        }
    }
}
