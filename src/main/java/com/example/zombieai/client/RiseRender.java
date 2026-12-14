package com.example.zombieai.client;

import com.example.zombieai.ai.RisePose;
import com.example.zombieai.ZombieAIMod;
import com.example.zombieai.ai.RiseMath;
import com.example.zombieai.ai.ZombieScale;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws a getting-up zombie part by part. The zombie's OWN renderer does the drawing (so the model, textures and
 * variations of resource packs / Entity Model Features / Entity Texture Features stay): it is called once per body part with
 * only that part visible, and each time the part is moved to where the animation wants it. Armor and held items are left
 * out while it gets up. If that fails, a plain vanilla-model draw is the fallback.
 */
@Mod.EventBusSubscriber(modid = ZombieAIMod.MODID, value = Dist.CLIENT)
public final class RiseRender {
    private RiseRender() {}

    /** True while the zombie's own renderer is being called by this class (other handlers should leave the draw alone). */
    public static boolean inPass;
    private static boolean multipassBroken;

    // ------------------------------------------------------------------------------------------ part-by-part pose through the pack's own model
    private static boolean pushed;
    private static boolean partMode = true;      // false after the model turned out not to draw through its part fields
    private static int partFails;
    private static boolean active, called;
    private static float curG = 1.0F;
    private static float curW = 1.0F;   // 1 = the pose replaces the live one, less = blended with it
    private static final float[][] TARGET = new float[7][8];   // joint x, y, z, angle, splay, roll, own yaw, whole-body roll (L frame)
    private static final float[][] BLEND = new float[7][6];   // the ragdoll's last pose, for the first ticks of the get-up that follows it
    private static final float[][] MODEL = new float[7][6];   // the same targets in the part's own terms: x, y, z, xRot, yRot, zRot (worked out once per frame)
    private static final Matrix4f TMP_R = new Matrix4f(), TMP_M = new Matrix4f();
    private static final Matrix4f FLIP = new Matrix4f().scale(-1.0F, -1.0F, 1.0F);
    private static final java.util.IdentityHashMap<ModelPart, PartProxy> PROXIES = new java.util.IdentityHashMap<>();
    private static float curRoll;   // whole-body roll of the pose being drawn (a fall onto the side)
    private static java.lang.reflect.Field[] partFields;
    private static final ModelPart[] ORIG = new ModelPart[7];

    /**
     * Stands in for one part of the model while a zombie gets up. The pose (position + angles) is written straight into the
     * real part for the moment it is drawn, so whatever the pack animated (Fresh Animations offsets, idle angles) cannot leave
     * the part detached from the body. The real part still draws itself (model, children, textures of the pack / EMF / ETF).
     * Mods that read the part's pose themselves (PixelGore's voxel body) call translateAndRotate and get the same pose.
     */
    private static final class PartProxy extends ModelPart {
        private final ModelPart orig;
        private final int idx;
        private final float[] saved = new float[6];

        PartProxy(ModelPart orig, int idx) {
            super(java.util.List.of(), java.util.Map.of());
            this.orig = orig;
            this.idx = idx;
            this.skipDraw = orig.skipDraw;   // PixelGore has already hidden the vanilla parts (skipDraw) when the stand-in is installed
            this.visible = orig.visible;
        }

        /**
         * Other mods switch ModelPart flags on the model's own parts (PixelGore: skipDraw = true to hide the vanilla body,
         * lifted while it records what the other layers draw - Hematic's blood, skin weathering -, set back after the
         * render). They reach the parts through getAllParts(); a stand-in with no children would take those flags
         * itself and the real parts would never get them: the layers then draw nothing while a pose plays and the
         * recorded blood / weathering colour is lost (white). The stand-in therefore passes the real subtree on.
         */
        @Override
        public java.util.stream.Stream<ModelPart> getAllParts() {
            return java.util.stream.Stream.concat(java.util.stream.Stream.of(this), orig.getAllParts());
        }

        private void pose() {
            ModelPart o = orig;
            saved[0] = o.x; saved[1] = o.y; saved[2] = o.z; saved[3] = o.xRot; saved[4] = o.yRot; saved[5] = o.zRot;
            float[] q = MODEL[idx];
            float w = curW;
            o.x = saved[0] + (q[0] - saved[0]) * w;
            o.y = saved[1] + (q[1] - saved[1]) * w;
            o.z = saved[2] + (q[2] - saved[2]) * w;
            o.xRot = saved[3] + (q[3] - saved[3]) * w;
            o.yRot = saved[4] + (q[4] - saved[4]) * w;
            o.zRot = saved[5] + (q[5] - saved[5]) * w;
            // the stand-in's own fields carry the pose too: layers that copy the parent's part poses (armor, Hematic's
            // blood on armor) read them and so stay attached to the moving body
            this.x = o.x; this.y = o.y; this.z = o.z; this.xRot = o.xRot; this.yRot = o.yRot; this.zRot = o.zRot;
        }

        private void unpose() {
            orig.x = saved[0]; orig.y = saved[1]; orig.z = saved[2];
            orig.xRot = saved[3]; orig.yRot = saved[4]; orig.zRot = saved[5];
        }

        @Override
        public void translateAndRotate(PoseStack ps) {
            if (!active) { orig.translateAndRotate(ps); return; }
            pose();
            try { orig.translateAndRotate(ps); } finally { unpose(); }
        }

        @Override
        public void render(PoseStack ps, VertexConsumer vc, int light, int overlay, float r, float g, float b, float a) {
            if (!active) { orig.render(ps, vc, light, overlay, r, g, b, a); return; }
            called = true;
            pose();
            try { orig.render(ps, vc, light, overlay, r, g, b, a); } finally { unpose(); }
        }
    }

    /** One stand-in per real part, kept: nothing is allocated per frame. */
    private static PartProxy proxyFor(ModelPart orig, int i) {
        PartProxy p = PROXIES.get(orig);
        if (p == null) {
            if (PROXIES.size() > 64) PROXIES.clear();   // models were rebuilt (resource reload)
            p = new PartProxy(orig, i);
            PROXIES.put(orig, p);
        }
        p.skipDraw = orig.skipDraw;   // the flags of the real part now (PixelGore sets them anew every frame)
        p.visible = orig.visible;
        return p;
    }

    private static boolean swapParts(HumanoidModel<?> m, boolean install) {
        try {
            if (partFields == null) {
                ModelPart[] mp = {m.rightLeg, m.leftLeg, m.body, m.rightArm, m.leftArm, m.head, m.hat};
                java.lang.reflect.Field[] fs = new java.lang.reflect.Field[7];
                for (java.lang.reflect.Field f : HumanoidModel.class.getDeclaredFields()) {
                    if (f.getType() != ModelPart.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object v = f.get(m);
                    for (int i = 0; i < 7; i++) if (v == mp[i]) fs[i] = f;
                }
                for (java.lang.reflect.Field f : fs) if (f == null) return false;
                partFields = fs;
            }
            if (install) {
                ORIG[0] = m.rightLeg; ORIG[1] = m.leftLeg; ORIG[2] = m.body; ORIG[3] = m.rightArm;
                ORIG[4] = m.leftArm; ORIG[5] = m.head; ORIG[6] = m.hat;
                for (int i = 0; i < 7; i++) partFields[i].set(m, proxyFor(ORIG[i], i));
            } else {
                for (int i = 0; i < 7; i++) if (ORIG[i] != null) partFields[i].set(m, ORIG[i]);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            ZombieAIMod.LOGGER.warn("Could not swap the model parts for the get-up: {}", ex.toString());
            return false;
        }
    }

    private static float wrapRad(float a) {
        a = (float) Math.IEEEremainder(a, 2.0 * Math.PI);
        return a;
    }

    private static String sayOnce = "";

    /** One chat line per distinct message: tells the player how the get-up is really being drawn. */
    private static void say(String msg) {
        if (msg.equals(sayOnce)) return;
        sayOnce = msg;
        var pl = net.minecraft.client.Minecraft.getInstance().player;
        if (pl != null) pl.displayClientMessage(net.minecraft.network.chat.Component.literal("[getup build fd9] " + msg), false);
    }

    private static void joint(int i, float x, float y, float z, float a, float splay, float roll, float yaw) {
        float[] t = TARGET[i];
        float br = curRoll;
        if (br != 0.0F) { float nx = RisePose.rollX(x, y, br), ny = RisePose.rollY(x, y, br); x = nx; y = ny; }
        t[0] = x; t[1] = y; t[2] = z; t[3] = a; t[4] = splay; t[5] = roll; t[6] = yaw; t[7] = br;
        // entity frame -> the part's own terms (x and y flipped, z-y-x angles), once here instead of at every draw of the part
        TMP_R.identity().rotateZ(rad(br)).rotateY(rad(splay)).rotateZ(rad(roll)).rotateX(rad(a)).rotateY(rad(yaw));
        FLIP.mul(TMP_R, TMP_M).mul(FLIP);
        float sb = Mth.clamp(-TMP_M.m02(), -1.0F, 1.0F);
        float[] m = MODEL[i];
        m[0] = -16.0F * x;
        m[1] = 24.016F - 16.0F * y;
        m[2] = 16.0F * z;
        m[4] = (float) Math.asin(sb);
        if (Math.abs(sb) < 0.9999F) { m[3] = (float) Math.atan2(TMP_M.m12(), TMP_M.m22()); m[5] = (float) Math.atan2(TMP_M.m01(), TMP_M.m00()); }
        else { m[3] = (float) Math.atan2(-TMP_M.m21(), TMP_M.m11()); m[5] = 0.0F; }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> ev) {
        pushed = false;
        active = false;
        LivingEntity e = ev.getEntity();
        if (!ZombieScale.applies(e)) return;
        float pt = ev.getPartialTick();
        // A fake-dead zombie lies in its PixelGore ragdoll: every part is drawn where the ragdoll's part is.
        if (FakeDeathClient.active(e) && !RiseClient.active(e) && partMode && ev.getRenderer().getModel() instanceof HumanoidModel<?> fhm) {
            float yawNow = FakeDeathClient.yaw(e);
            e.yBodyRot = yawNow; e.yBodyRotO = yawNow;   // the yaw it fell with, whatever the client's smoothing of the rotation does
            if (FakeDeathClient.fill(e, pt, yawNow, ZombieScale.of(e), MODEL)) {
                curW = FakeDeathClient.fallIn(e, pt);   // the first ticks come out of the pose it stood in
                curRoll = 0.0F;
                curG = e instanceof Husk ? 1.0625F : 1.0F;
                if (swapParts(fhm, true)) {
                    active = true;
                    called = false;
                    return;
                }
            }
        }
        RiseClient.Time tm = RiseClient.time(e, pt);
        RisePose.Out o;
        float dz = 0.0F;
        curW = 1.0F;
        if (tm != null) {
            o = RisePose.pose(tm.variant, tm.t, tm.roll, tm.seed, tm.limbs);
            // A get-up that starts from the zombie's own live body (crawler, headshot fall) fades in from the pose the model is
            // drawn in; every get-up gives the body back to the live pose over its last ticks (it has found its balance by then).
            // A get-up that starts from a corpse never fades in: it starts from the ragdoll's own pose.
            if (tm.live) curW = Math.min(curW, RisePose.sm(tm.t / 7.0F));
            if (!tm.hold && tm.total > 0) curW = Math.min(curW, 1.0F - RisePose.sm((tm.t - (tm.total - 10.0F)) / 10.0F));
            // the crawling get-ups really move forward; the headshot fall is drawn where the zombie is (it was pushed back by the hit)
            dz = RiseMath.isFall(tm.variant) ? 0.0F : tm.moved;
        } else {
            ReactClient.Result rr = ReactClient.pose(e, pt);   // scream / headshot stagger: standing poses, blended with the live pose
            if (rr == null) return;
            o = rr.out;
            curW = rr.weight;
        }

        curRoll = o.roll;
        if (tm != null && !(ev.getRenderer().getModel() instanceof HumanoidModel<?>)) say("model class " + ev.getRenderer().getModel().getClass().getName() + " is NOT a HumanoidModel: whole-body fallback, limbs cannot move separately");
        if (tm != null && tm.hasOrigin) {
            // drawn at the place and with the yaw the server gave, from the very first frame: the client's own smoothing of the entity's
            // position and rotation (it slides / turns the body over a few ticks after the server moved it) is not seen
            e.yBodyRot = tm.yaw; e.yBodyRotO = tm.yaw;
        }
        if (partMode && ev.getRenderer().getModel() instanceof HumanoidModel<?> hm) {
            curG = e instanceof Husk ? 1.0625F : 1.0F;
            joint(0, 0.119F, o.hipY, o.hipZ + dz, o.leg[0], o.legSplay[0], 0, 0);
            joint(1, -0.119F, o.hipY, o.hipZ + dz, o.leg[1], o.legSplay[1], 0, 0);
            joint(2, 0.0F, o.neckY, o.neckZ + dz, o.torso, 0, 0, 0);
            joint(3, 0.3125F, o.shoulderY[0], o.shoulderZ[0] + dz, o.arm[0], o.armSplay[0], o.armRoll[0], 0);
            joint(4, -0.3125F, o.shoulderY[1], o.shoulderZ[1] + dz, o.arm[1], o.armSplay[1], o.armRoll[1], 0);
            joint(5, 0.0F, o.neckY, o.neckZ + dz, o.head, 0, o.headRoll, o.headYaw);
            joint(6, 0.0F, o.neckY, o.neckZ + dz, o.head, 0, o.headRoll, o.headYaw);
            if (tm != null && !tm.live && tm.t < 8.0F) {
                // a get-up that follows a ragdoll starts from the ragdoll's last drawn pose and takes over from it within a few ticks
                Vec3 org = tm.hasOrigin ? new Vec3(tm.ox, tm.oy, tm.oz) : e.getPosition(pt);
                if (FakeDeathClient.fillEnded(e, org, tm.hasOrigin ? tm.yaw : e.yBodyRot, ZombieScale.of(e), BLEND)) {
                    float w = RisePose.sm(tm.t / 8.0F);
                    for (int i = 0; i < 7; i++) for (int k = 0; k < 6; k++) {
                        MODEL[i][k] = k < 3 ? Mth.lerp(w, BLEND[i][k], MODEL[i][k]) : BLEND[i][k] + w * wrapRad(MODEL[i][k] - BLEND[i][k]);
                    }
                }
            }
            if (tm != null && tm.hasOrigin && tm.t < tm.total - 0.5F) {
                // where the server put it, not where the client's smoothing has got to
                Vec3 cur = e.getPosition(pt);
                PoseStack ps0 = ev.getPoseStack();
                ps0.pushPose();
                pushed = true;
                ps0.translate(tm.ox - cur.x, tm.oy - cur.y, tm.oz - cur.z);
            }
            if (swapParts(hm, true)) {
                active = true;
                called = false;
                return;
            }
            partMode = false;
            say("could not swap the model parts: whole-body fallback");
        }

        if (tm == null) return;   // the scream / stagger never use the whole-body fallback

        // Fallback (the model does not draw through its part fields): the whole body pivots about the feet.
        float a = Mth.clamp(o.torso, -95.0F, 95.0F);
        float sin = Mth.sin(rad(a));
        float lying = Math.abs(sin);
        float t = tm.t;
        float spasm = (t % 37.0F) < 3.0F ? 2.2F : 1.0F;
        float yawNow = 180.0F - Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        PoseStack ps = ev.getPoseStack();
        ps.pushPose();
        pushed = true;
        ps.mulPose(Axis.YP.rotationDegrees(yawNow));
        ps.translate(0.0F, 0.13F * lying, -0.9F * sin);
        if (o.roll != 0.0F) {   // a fall onto the side: about the lower edge of the body
            float px = RisePose.PIVOT_X * Mth.clamp(Math.abs(o.roll) / 25.0F, 0.0F, 1.0F) * Math.signum(-o.roll);
            ps.translate(px, RisePose.ROLL_LIFT * Math.abs(Mth.sin(rad(o.roll))), 0.0F);
            ps.mulPose(Axis.ZP.rotationDegrees(o.roll));
            ps.translate(-px, 0.0F, 0.0F);
        }
        ps.mulPose(Axis.XP.rotationDegrees(a));
        ps.mulPose(Axis.ZP.rotationDegrees(2.5F * lying * spasm * Mth.sin(t * 1.7F) + 1.5F * lying * Mth.sin(t * 0.43F)));
        ps.mulPose(Axis.YP.rotationDegrees(-yawNow));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> ev) {
        if (active) {
            active = false;
            if (ev.getRenderer().getModel() instanceof HumanoidModel<?> hm) swapParts(hm, false);
            if (!called && partMode && ++partFails >= 3) {
                partMode = false;
                ZombieAIMod.LOGGER.warn("[undread] this zombie model does not draw through its part fields: the get-up moves the whole body instead");
                say("this zombie model does not draw through its part fields: WHOLE-BODY fallback (another mod's model?)");
            } else if (called && partFails > 0) {
                partFails = 0;
            }
        }
        if (pushed) {
            pushed = false;
            ev.getPoseStack().popPose();
        }
    }

    private static float rad(float d) { return d * Mth.DEG_TO_RAD; }

    private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean multipass(RenderLivingEvent.Pre<?, ?> ev, LivingEntity e, RiseClient.Time tm, float pt) {
        LivingEntityRenderer r = ev.getRenderer();
        if (!(r.getModel() instanceof HumanoidModel m)) return false;
        RisePose.Out o = RisePose.pose(tm.variant, tm.t, tm.roll, tm.seed, tm.limbs);
        float dz = tm.moved;
        float s = ZombieScale.of(e);
        float g = e instanceof Husk ? 1.0625F : 1.0F;
        float sg = s * g;
        float yaw = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);

        // where the model puts every part by itself (idle pose): the draw is corrected from there to the animation's pose
        m.prepareMobModel(e, 0.0F, 0.0F, pt);
        m.setupAnim(e, 0.0F, 0.0F, e.tickCount + pt, 0.0F, 0.0F);
        ModelPart[] parts = {m.rightLeg, m.leftLeg, m.body, m.rightArm, m.leftArm, m.head};
        float[][] base = new float[6][];
        for (int i = 0; i < 6; i++) base[i] = new float[]{parts[i].x, parts[i].y, parts[i].z, parts[i].xRot, parts[i].yRot, parts[i].zRot};
        boolean[] vis = new boolean[7];
        ModelPart[] all = {m.rightLeg, m.leftLeg, m.body, m.rightArm, m.leftArm, m.head, m.hat};
        for (int i = 0; i < 7; i++) vis[i] = all[i].visible;

        // joints (x, y, z), angle, splay, roll, own yaw
        float[][] j = {
                {0.119F, o.hipY, o.hipZ + dz, o.leg[0], o.legSplay[0], 0, 0},
                {-0.119F, o.hipY, o.hipZ + dz, o.leg[1], o.legSplay[1], 0, 0},
                {0.0F, o.neckY, o.neckZ + dz, o.torso, 0, 0, 0},
                {0.3125F, o.shoulderY[0], o.shoulderZ[0] + dz, o.arm[0], o.armSplay[0], 0, 0},
                {-0.3125F, o.shoulderY[1], o.shoulderZ[1] + dz, o.arm[1], o.armSplay[1], 0, 0},
                {0.0F, o.neckY, o.neckZ + dz, o.head, 0, o.headRoll, o.headYaw}
        };

        ItemStack[] kept = new ItemStack[SLOTS.length];
        for (int i = 0; i < SLOTS.length; i++) { kept[i] = e.getItemBySlot(SLOTS[i]); e.setItemSlot(SLOTS[i], ItemStack.EMPTY); }
        PoseStack ps = ev.getPoseStack();
        inPass = true;
        try {
            for (int p = 0; p < 6; p++) {
                for (int i = 0; i < 7; i++) all[i].visible = false;
                parts[p].visible = true;
                if (p == 5) m.hat.visible = true;
                float[] b = base[p];
                Matrix4f mr = new Matrix4f().scale(-1.0F, -1.0F, 1.0F).scale(g).translate(0.0F, -1.501F, 0.0F)
                        .translate(b[0] / 16.0F, b[1] / 16.0F, b[2] / 16.0F).rotateZYX(b[5], b[4], b[3]);
                float[] q = j[p];
                Matrix4f d = new Matrix4f().translate(sg * q[0], sg * q[1], sg * q[2])
                        .rotateY(rad(q[4])).rotateZ(rad(q[5])).rotateX(rad(q[3])).rotateY(rad(q[6]))
                        .scale(-1.0F, -1.0F, 1.0F).scale(sg);
                Matrix4f x = d.mul(mr.invert(), new Matrix4f());
                ps.pushPose();
                ps.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
                ps.last().pose().mul(x);
                ps.last().normal().mul(x.normal(new Matrix3f()));
                ps.mulPose(Axis.YP.rotationDegrees(yaw - 180.0F));
                r.render(e, yaw, pt, ps, ev.getMultiBufferSource(), ev.getPackedLight());
                ps.popPose();
            }
        } finally {
            inPass = false;
            for (int i = 0; i < 7; i++) all[i].visible = vis[i];
            for (int i = 0; i < SLOTS.length; i++) e.setItemSlot(SLOTS[i], kept[i]);
        }
        return true;
    }

    private static final VertexConsumer NOOP = new VertexConsumer() {
        @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() {}
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}
    };

    private static final java.util.Map<Integer, Object[]> SKIN = new java.util.HashMap<>();
    private static boolean skinLogged;

    /**
     * The render type (= the skin) the zombie's own renderer really uses: it is drawn once, microscopic and into a buffer that
     * throws everything away, and the first textured entity render type it asks for is kept. That includes whatever resource packs,
     * Entity Texture Features, or PixelGore decide for this zombie. Re-checked every few seconds.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static RenderType skinType(RenderLivingEvent.Pre<?, ?> ev, LivingEntity e, float yaw, float pt) {
        Object[] c = SKIN.get(e.getId());
        if (c != null && (Integer) c[1] > e.tickCount) return (RenderType) c[0];
        final RenderType[] found = new RenderType[1];
        MultiBufferSource src = rt -> {
            if (found[0] == null) {
                String d = rt.toString();
                if (d.contains("textures/entity") && !d.contains("armor")) found[0] = rt;
            }
            return NOOP;
        };
        PoseStack tiny = new PoseStack();
        tiny.scale(1.0E-4F, 1.0E-4F, 1.0E-4F);
        inPass = true;
        try {
            ((LivingEntityRenderer) ev.getRenderer()).render(e, yaw, pt, tiny, src, ev.getPackedLight());
        } catch (RuntimeException ex) {
            if (!skinLogged) { skinLogged = true; ZombieAIMod.LOGGER.warn("Could not read the zombie's skin from its renderer: {}", ex.toString()); }
        } finally {
            inPass = false;
        }
        RenderType chosen = found[0];
        if (chosen == null) chosen = RenderType.entityCutoutNoCull(((EntityRenderer) ev.getRenderer()).getTextureLocation(e));
        if (SKIN.size() > 64) SKIN.clear();
        SKIN.put(e.getId(), new Object[]{chosen, e.tickCount + 100});
        if (!skinLogged) { skinLogged = true; ZombieAIMod.LOGGER.info("[undread] get-up skin: {}", chosen); }
        return chosen;
    }

    /** Fallback: the vanilla model drawn directly (no pack models / textures variations). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void own(RenderLivingEvent.Pre<?, ?> ev, LivingEntity e, RiseClient.Time tm, float pt) {
        HumanoidModel<?> m = (HumanoidModel<?>) ev.getRenderer().getModel();
        RisePose.Out o = RisePose.pose(tm.variant, tm.t, tm.roll, tm.seed, tm.limbs);
        float dz = tm.moved;
        float yaw = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        VertexConsumer vc = ev.getMultiBufferSource().getBuffer(skinType(ev, e, yaw, pt));
        int light = ev.getPackedLight();
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0.0F);
        float s = ZombieScale.of(e);
        PoseStack ps = ev.getPoseStack();
        ps.pushPose();
        ps.scale(s, s, s);
        if (e instanceof Husk) ps.scale(1.0625F, 1.0625F, 1.0625F);
        ps.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
        part(ps, vc, light, overlay, m.rightLeg, 0.119F, o.hipY, o.hipZ + dz, o.leg[0], o.legSplay[0], 0, 0);
        part(ps, vc, light, overlay, m.leftLeg, -0.119F, o.hipY, o.hipZ + dz, o.leg[1], o.legSplay[1], 0, 0);
        part(ps, vc, light, overlay, m.body, 0.0F, o.neckY, o.neckZ + dz, o.torso, 0, 0, 0);
        part(ps, vc, light, overlay, m.rightArm, 0.3125F, o.shoulderY[0], o.shoulderZ[0] + dz, o.arm[0], o.armSplay[0], 0, 0);
        part(ps, vc, light, overlay, m.leftArm, -0.3125F, o.shoulderY[1], o.shoulderZ[1] + dz, o.arm[1], o.armSplay[1], 0, 0);
        part(ps, vc, light, overlay, m.head, 0.0F, o.neckY, o.neckZ + dz, o.head, 0, o.headRoll, o.headYaw);
        part(ps, vc, light, overlay, m.hat, 0.0F, o.neckY, o.neckZ + dz, o.head, 0, o.headRoll, o.headYaw);
        ps.popPose();
    }

    private static void part(PoseStack ps, VertexConsumer vc, int light, int overlay, ModelPart p,
                             float x, float y, float z, float a, float splay, float roll, float yawDeg) {
        p.resetPose();
        p.setPos(0.0F, 0.0F, 0.0F);
        p.setRotation(0.0F, 0.0F, 0.0F);
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(Axis.YP.rotationDegrees(splay));
        ps.mulPose(Axis.ZP.rotationDegrees(roll));
        ps.mulPose(Axis.XP.rotationDegrees(a));
        ps.mulPose(Axis.YP.rotationDegrees(yawDeg));
        ps.scale(-1.0F, -1.0F, 1.0F);
        p.render(ps, vc, light, overlay);
        ps.popPose();
        p.resetPose();
    }
}
