package com.example.zombieai.client;

import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.ai.ZombieScale;
import com.example.zombieai.config.ZombieAIConfig;
import com.example.zombieai.net.HitReactPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Zombie body poses of this mod, drawn by moving the render PoseStack (the zombie model has no hooks):
 *  - upper body knocked around by a hit, or leaning back to scream: the body is tilted about the hips while the
 *    legs stay where they are (hidden for that draw, drawn again untilted afterwards).
 * The server marks the scream pose with a frozen-tick value above what powder snow can ever give.
 * When PixelGore is installed it draws its own body (voxels): the leg trick is left to it.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID, value = Dist.CLIENT)
public class ScreamTiltHandler {
    private static final boolean PIXELGORE = ModList.get().isLoaded("pixelgore");

    private static boolean legsHidden;
    private static boolean tiltPushed;       // upper-body tilt: one pushed pose
    private static boolean squeezePushed;    // wall squeeze (outermost pushed pose)
    private static final float[] AGE = new float[1];

    private static boolean screamActive(LivingEntity e) {
        return e instanceof Zombie && e.getTicksFrozen() >= 190;
    }

    private static float smooth(float u) {
        u = Mth.clamp(u, 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        tiltPushed = false;
        if (RiseRender.inPass) return;
        if (RiseClient.active(e) || ReactClient.active(e)) return;   // part-by-part poses are playing
        legsHidden = false;
        squeezePushed = false;
        if (event.isCanceled() || !ZombieScale.applies(e)) return;
        float pt = event.getPartialTick();
        PoseStack ps = event.getPoseStack();
        // Wall squeeze (Touch'n Motion's, for zombies): shifts / turns the whole model; it is the outermost pose.
        float squeezeTurn = 0.0F;
        if (WallSqueezeClient.push(e, ps, pt)) {
            squeezePushed = true;
            squeezeTurn = WallSqueezeClient.lastTurnDegrees();
        }
        // what the renderer applies itself (+ the squeeze turn, which sits in front of it)
        float yawNow = 180.0F - Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot) + squeezeTurn;
        HitReactClient.Reaction r = HitReactClient.get(e, pt, AGE);

        // ---- upper body: knocked by a hit and / or leaning back to scream
        float pitch = 0.0F;
        float roll = 0.0F;
        float twist = 0.0F;
        if (r != null && r.kind == HitReactPacket.KIND_RECOIL) {
            float env = HitReactClient.recoilEnvelope(AGE[0]);
            pitch += r.pitchBack * env;
            roll += r.rollRight * env;
            twist += r.twistBack * env;
        }
        // The scream no longer leans the torso back (the head and arms are animated by ReactClient).
        if (Math.abs(pitch) < 0.05F && Math.abs(roll) < 0.05F && Math.abs(twist) < 0.05F) return;

        double hips = 0.75;   // hip height in model units (the mod's size scaling is already on the stack)
        ps.pushPose();
        ps.translate(0.0, hips, 0.0);
        ps.mulPose(Axis.YP.rotationDegrees(yawNow));
        ps.mulPose(Axis.ZP.rotationDegrees(-roll));     // lean to the zombie's right
        ps.mulPose(Axis.XP.rotationDegrees(pitch));     // lean backwards
        ps.mulPose(Axis.YP.rotationDegrees(-twist));    // right shoulder goes back
        ps.mulPose(Axis.YP.rotationDegrees(-yawNow));
        ps.translate(0.0, -hips, 0.0);
        tiltPushed = true;

        if (!PIXELGORE && ZombieAIConfig.SCREAM_KEEP_LEGS.get() && !e.isBaby() && !e.isInvisible()
                && event.getRenderer().getModel() instanceof HumanoidModel<?> m) {
            m.leftLeg.visible = false;
            m.rightLeg.visible = false;
            legsHidden = true;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity e = event.getEntity();
        PoseStack ps = event.getPoseStack();
        if (tiltPushed) {
            tiltPushed = false;
            ps.popPose();   // the tilt
            if (legsHidden) {
                legsHidden = false;
                drawLegsUntilted(event, e, ps);   // still inside the squeeze pose, if there is one
            }
        }
        if (squeezePushed) {
            squeezePushed = false;
            ps.popPose();   // the wall squeeze
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void drawLegsUntilted(RenderLivingEvent.Post<?, ?> event, LivingEntity e, PoseStack ps) {
        if (!(event.getRenderer().getModel() instanceof HumanoidModel<?> m)) return;
        m.leftLeg.visible = true;
        m.rightLeg.visible = true;
        try {
            // The same transform LivingEntityRenderer uses, WITHOUT the tilt.
            float yaw = Mth.rotLerp(event.getPartialTick(), e.yBodyRotO, e.yBodyRot);
            if (e.isFullyFrozen() || (e instanceof Zombie z && z.isUnderWaterConverting())) {   // the shiver
                yaw += (float) (Math.cos(e.tickCount * 3.25D) * Math.PI * 0.4D);
            }
            ResourceLocation tex = ((EntityRenderer) event.getRenderer()).getTextureLocation(e);
            VertexConsumer vc = event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(tex));
            int overlay = LivingEntityRenderer.getOverlayCoords(e, 0.0F);

            ps.pushPose();
            ps.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
            ps.scale(-1.0F, -1.0F, 1.0F);
            if (e instanceof Husk) {
                ps.scale(1.0625F, 1.0625F, 1.0625F);
            }
            ps.translate(0.0F, -1.501F, 0.0F);
            m.leftLeg.render(ps, vc, event.getPackedLight(), overlay);
            m.rightLeg.render(ps, vc, event.getPackedLight(), overlay);
            ps.popPose();
        } catch (RuntimeException ex) {
            ZombieAIMod.LOGGER.warn("Leg render failed (set screamKeepLegsStill = false): {}", ex.toString());
        }
    }
}
