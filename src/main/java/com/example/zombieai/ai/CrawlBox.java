package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A crawling zombie's head sticks out of its (standing-size) hitbox, so shots at it flew past. While it crawls its hitbox is the
 * box around PixelGore's boxes of the crawling body parts; when it stops crawling the normal box comes back.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID)
public final class CrawlBox {
    private CrawlBox() {}

    private static final String K = "zombieai_crawlbox";

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Zombie mob) || mob.level().isClientSide() || !BodyHeal.PIXELGORE) return;
        var d = mob.getPersistentData();
        boolean busy = d.getBoolean("zombieai_rising") || FakeDeath.isDown(mob) || BodyBox.bodyOf(mob) != null;
        if (!busy && BodyHeal.crawling(mob)) {
            AABB b = BodyHeal.crawlBox(mob);
            if (b != null) {
                mob.setBoundingBox(b);
                d.putBoolean(K, true);
            }
        } else if (d.getBoolean(K)) {
            d.remove(K);
            if (!busy) mob.refreshDimensions();   // the normal box again
        }
    }
}
