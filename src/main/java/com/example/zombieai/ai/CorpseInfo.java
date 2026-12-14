package com.example.zombieai.ai;

import com.example.zombieai.ZombieAIMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.Map;

/** How a PixelGore corpse lies (face down or not) and which way it rests. Reflection only. */
public final class CorpseInfo {
    private CorpseInfo() {}

    private static boolean ready, failed;
    private static Field ragdollField;
    private static EntityDataAccessor<CompoundTag> poseAccessor;
    private static Constructor<?> ctor;
    private static Method transforms, tTrans, tRot, yawRot, restYaw;
    private static final int TORSO = 1, R_ARM = 2, L_ARM = 3;

    @SuppressWarnings("unchecked")
    private static boolean init() {
        if (failed) return false;
        if (ready) return true;
        if (!BodyHeal.available()) return false;
        try {
            Class<?> ce = BodyHeal.corpseClass;
            Class<?> rag = Class.forName("com.pixelg.gore.entity.CorpseRagdoll");
            Class<?> tr = Class.forName("com.pixelg.gore.entity.CorpseRagdoll$Transform");
            Class<?> body = Class.forName("com.pixelg.gore.body.BodyState");
            Field acc = ce.getDeclaredField("RAGDOLL_PART_POSE");
            acc.setAccessible(true);
            poseAccessor = (EntityDataAccessor<CompoundTag>) acc.get(null);
            ctor = rag.getDeclaredConstructor(body, Vec3.class, Quaternionf.class, Vec3.class, double.class, boolean.class);
            ctor.setAccessible(true);
            transforms = rag.getDeclaredMethod("transforms");
            tTrans = tr.getDeclaredMethod("translation");
            tRot = tr.getDeclaredMethod("rotation");
            yawRot = ce.getDeclaredMethod("yawRotation", float.class);
            restYaw = ce.getMethod("getRestYaw");
            for (Method m : new Method[]{transforms, tTrans, tRot, yawRot}) m.setAccessible(true);
            ready = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            failed = true;
            ZombieAIMod.LOGGER.warn("Corpse orientation unknown (PixelGore API not found): {}", e.toString());
            return false;
        }
    }

    /** The yaw the corpse rests with (the zombie gets up facing it), or the fallback. */
    public static float restYaw(Entity corpse, float fallback) {
        if (!init()) return fallback;
        try {
            return (Float) restYaw.invoke(corpse);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return fallback;
        }
    }

    private static org.joml.Vector3f rot(Quaternionf q, org.joml.Vector3f v) {
        return q.transform(new org.joml.Vector3f(v));
    }

    /** True when the corpse lies on its stomach. Unknown = false (on the back). */
    public static boolean faceDown(Entity corpse, Object body, double groundY, float yaw) {
        if (body == null || !init()) return false;
        try {
            CompoundTag tag = corpse.getEntityData().get(poseAccessor);
            int mask = tag.getInt("Mask");
            int[] d = tag.getIntArray("Data");
            Quaternionf ql = null;
            int k = 0;
            for (int i = 0; i < 16; i++) {
                if ((mask & (1 << i)) == 0 || k + 7 > d.length) continue;
                if (i == TORSO) ql = new Quaternionf(d[k + 3] / 32767.0F, d[k + 4] / 32767.0F, d[k + 5] / 32767.0F, d[k + 6] / 32767.0F).normalize();
                k += 7;
            }
            if (ql == null) return false;
            Quaternionf yq = (Quaternionf) yawRot.invoke(null, yaw);
            Vec3 origin = corpse.position();
            Vec3 center = new Vec3(corpse.getX(), groundY + 0.98, corpse.getZ());
            Object standing = ctor.newInstance(body, center, yq, Vec3.ZERO, 0.0, false);
            Vec3[] st = new Vec3[16];
            Quaternionf[] sq = new Quaternionf[16];
            for (Map.Entry<?, ?> en : ((EnumMap<?, ?>) transforms.invoke(standing)).entrySet()) {
                int i = ((Enum<?>) en.getKey()).ordinal();
                st[i] = ((Vec3) tTrans.invoke(en.getValue())).subtract(origin);
                sq[i] = new Quaternionf((Quaternionf) tRot.invoke(en.getValue()));
            }
            if (st[L_ARM] == null || st[R_ARM] == null || sq[TORSO] == null) return false;
            Vec3 side = st[L_ARM].subtract(st[R_ARM]);
            Vec3 front = side.cross(new Vec3(0, 1, 0)).normalize();
            org.joml.Vector3f local = rot(new Quaternionf(sq[TORSO]).invert(), new org.joml.Vector3f((float) front.x, (float) front.y, (float) front.z));
            org.joml.Vector3f lying = rot(ql, local);
            ZombieAIMod.LOGGER.info("[undread] corpse front vector y = {} -> {}", lying.y, lying.y < 0 ? "face down" : "face up");
            return lying.y < 0.0F;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.warn("[undread] could not tell how the corpse lies: {}", e.toString());
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------ how it REALLY lies
    private static boolean lyReady, lyFailed;
    private static Field artField;
    private static Method lyTransforms, lyTrans, lyRot;

    private static boolean initLying() {
        if (lyReady) return true;
        if (lyFailed || !BodyHeal.available()) return false;
        try {
            Class<?> ce = BodyHeal.corpseClass;
            Class<?> rag = Class.forName("com.pixelg.gore.entity.CorpseRagdoll");
            Class<?> tr = Class.forName("com.pixelg.gore.entity.CorpseRagdoll$Transform");
            artField = ce.getDeclaredField("articulatedRagdoll");
            artField.setAccessible(true);
            lyTransforms = rag.getDeclaredMethod("transforms");
            lyTrans = tr.getDeclaredMethod("translation");
            lyRot = tr.getDeclaredMethod("rotation");
            lyRot.setAccessible(true);
            lyTransforms.setAccessible(true);
            lyTrans.setAccessible(true);
            lyReady = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            lyFailed = true;
            ZombieAIMod.LOGGER.warn("Corpse ragdoll not readable (PixelGore API not found): {}", e.toString());
            return false;
        }
    }

    /** +1 / -1: whether (left arm - right arm) x (head - feet) of PixelGore's body points the way the zombie faces. */
    private static float handedness(Object body, double groundY, float yaw, Vec3 origin) {
        if (body == null || !init()) return 1.0F;
        try {
            Quaternionf yq = (Quaternionf) yawRot.invoke(null, yaw);
            Vec3 center = new Vec3(origin.x, groundY + 0.98, origin.z);
            Object standing = ctor.newInstance(body, center, yq, Vec3.ZERO, 0.0, false);
            Vec3 head = null, rA = null, lA = null, rL = null, lL = null;
            for (Map.Entry<?, ?> en : ((EnumMap<?, ?>) transforms.invoke(standing)).entrySet()) {
                Vec3 v = (Vec3) tTrans.invoke(en.getValue());
                switch (((Enum<?>) en.getKey()).name()) {
                    case "HEAD": head = v; break;
                    case "RIGHT_ARM": rA = v; break;
                    case "LEFT_ARM": lA = v; break;
                    case "RIGHT_LEG": rL = v; break;
                    case "LEFT_LEG": lL = v; break;
                    default: break;
                }
            }
            if (head == null || rA == null || lA == null || rL == null || lL == null) return 1.0F;
            Vec3 up = head.subtract(rL.add(lL).scale(0.5)).normalize();
            Vec3 front = lA.subtract(rA).cross(up).normalize();
            double yr = Math.toRadians(yaw);
            Vec3 facing = new Vec3(-Math.sin(yr), 0.0, Math.cos(yr));   // where a zombie of this yaw looks
            return front.dot(facing) >= 0.0 ? 1.0F : -1.0F;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 1.0F;
        }
    }

    /**
     * How the corpse REALLY lies, measured from the positions of its simulated body parts (head, feet, arms), not from the way it
     * was made to fall: {1 = face down / 0 = face up, roll in degrees}. The roll is how far a body that lies face up has turned
     * onto its side about its long axis (0 = flat, -90 = on its right side, +90 = on its left side), face up or face down.
     * null = unknown.
     */
    public static float[] lying(Entity corpse, Object body, double groundY, float yaw) {
        try {
            if (initLying()) {
                Object rag = artField.get(corpse);
                if (rag != null) {
                    Vec3 head = null, rA = null, lA = null, rL = null, lL = null;
                    for (Map.Entry<?, ?> en : ((Map<?, ?>) lyTransforms.invoke(rag)).entrySet()) {
                        Vec3 v = (Vec3) lyTrans.invoke(en.getValue());
                        switch (((Enum<?>) en.getKey()).name()) {
                            case "HEAD": head = v; break;
                            case "RIGHT_ARM": rA = v; break;
                            case "LEFT_ARM": lA = v; break;
                            case "RIGHT_LEG": rL = v; break;
                            case "LEFT_LEG": lL = v; break;
                            default: break;
                        }
                    }
                    if (head != null && rA != null && lA != null && rL != null && lL != null) {
                        Vec3 lg = head.subtract(rL.add(lL).scale(0.5));
                        Vec3 sd = lA.subtract(rA).scale(handedness(body, groundY, yaw, corpse.position()));
                        if (lg.lengthSqr() > 1.0E-4 && sd.lengthSqr() > 1.0E-6) {
                            lg = lg.normalize();
                            sd = sd.subtract(lg.scale(sd.dot(lg)));
                            if (sd.lengthSqr() > 1.0E-6) {
                                sd = sd.normalize();
                                Vec3 fr = sd.cross(lg).normalize();   // where its front points
                                boolean down = fr.y < 0.0;
                                float roll = (float) Math.max(-90.0, Math.min(90.0, -Math.toDegrees(Math.atan2(sd.y, Math.abs(fr.y)))));
                                ZombieAIMod.LOGGER.info("[undread] corpse lies {} (front y = {}, side y = {}, roll {} deg)", down ? "face down" : "face up",
                                        String.format("%.2f", fr.y), String.format("%.2f", sd.y), Math.round(roll));
                                return new float[]{down ? 1.0F : 0.0F, roll};
                            }
                        }
                    }
                }
            }
            // The ragdoll cannot be read: PixelGore's own idea of how the body fell (it is right unless the body turned later).
            Object fd = corpse.getClass().getMethod("isFaceDown").invoke(corpse);
            return new float[]{Boolean.TRUE.equals(fd) ? 1.0F : 0.0F, 0.0F};
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.warn("[undread] could not tell how the corpse lies: {}", e.toString());
            return null;
        }
    }

    /** How a corpse lies, with the position of every limb in the terms of the get-up rig (see {@link #measure}). */
    public static final class Lying {
        public boolean down;
        public float roll;
        /** The yaw the zombie must have so that its lying body is along the axis the get-up expects. */
        public float yaw;
        /** torso, head, arm swing right / left, arm splay right / left, leg swing right / left, leg splay right / left (degrees); null = unknown */
        public float[] limbs;
        /** Where the hips of the ragdoll are in the world (null = unknown: the corpse's own position is used). */
        public Vec3 hip;
    }

    private static java.util.Map<String, Object> byName(Object map) {
        java.util.Map<String, Object> out = new java.util.HashMap<>();
        for (Map.Entry<?, ?> en : ((Map<?, ?>) map).entrySet()) out.put(((Enum<?>) en.getKey()).name(), en.getValue());
        return out;
    }

    /** The direction a part points to now: its direction while standing (worldDir), turned by what the ragdoll has done to it since. */
    private static org.joml.Vector3f partDir(Map<String, Object> actual, Map<String, Object> standing, String part, org.joml.Vector3f worldDir)
            throws ReflectiveOperationException {
        Quaternionf qs = new Quaternionf((Quaternionf) lyRot.invoke(standing.get(part)));
        org.joml.Vector3f local = qs.invert().transform(new org.joml.Vector3f(worldDir));
        return new Quaternionf((Quaternionf) lyRot.invoke(actual.get(part))).transform(local);
    }

    /** {swing, splay} of a limb in the rig: it hangs from its joint and points the way v (in rig axes: x right, y up, z back) says. */
    private static float[] swing(org.joml.Vector3f v) { return swing(v, true); }

    private static float[] swing(org.joml.Vector3f v, boolean flip) {
        float beta = (float) Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, -v.y))));
        float splay = Math.hypot(v.x, v.z) < 0.05 ? 0.0F : (float) Math.toDegrees(Math.atan2(-v.x, -v.z));
        if (flip && Math.abs(splay) > 90.0F) {   // the same direction: swung the other way, turned half a circle
            beta = -beta;
            splay -= Math.signum(splay) * 180.0F;
        }
        return new float[]{beta, splay};
    }


    // ------------------------------------------------------------------------------------------ a ragdoll owned by a living zombie
    private static Method mTick, mEncode, mWake, mApply, stepCenter, stepBounds, stepPose;
    private static Field fSleeping;
    private static int fakeState;   // 0 not tried, 1 ok, -1 failed

    private static boolean initFake() {
        if (fakeState != 0) return fakeState > 0;
        fakeState = -1;
        try {
            if (!init() || !initLying()) return false;
            Class<?> rc = ctor.getDeclaringClass();
            mTick = rc.getDeclaredMethod("tick", Entity.class); mTick.setAccessible(true);
            mEncode = rc.getDeclaredMethod("encodePose", Vec3.class); mEncode.setAccessible(true);
            mWake = rc.getDeclaredMethod("wake"); mWake.setAccessible(true);
            mApply = rc.getDeclaredMethod("applyPose", CompoundTag.class, Vec3.class); mApply.setAccessible(true);
            fSleeping = rc.getDeclaredField("sleeping"); fSleeping.setAccessible(true);
            Class<?> sc = Class.forName(rc.getName() + "$Step");
            stepCenter = sc.getDeclaredMethod("center"); stepCenter.setAccessible(true);
            stepBounds = sc.getDeclaredMethod("bounds"); stepBounds.setAccessible(true);
            stepPose = sc.getDeclaredMethod("poseChanged"); stepPose.setAccessible(true);
            fakeState = 1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.error("[fakedeath] PixelGore's ragdoll cannot be driven from here: {}", e.toString());
        }
        return fakeState > 0;
    }

    public static boolean fakeAvailable() { return initFake(); }

    /** A ragdoll of this body, standing where the zombie stands, moving with the given velocity (blocks per tick). */
    public static Object newRagdoll(Object body, Vec3 center, float bodyYaw, Vec3 velocity, double spin) throws ReflectiveOperationException {
        if (!initFake()) return null;
        Quaternionf yq = (Quaternionf) yawRot.invoke(null, 180.0F - bodyYaw);   // how CorpseEntity builds an upright body
        return ctor.newInstance(body, center, yq, velocity, spin, false);
    }

    /** One physics tick of the ragdoll against the world around mob. Returns {center, bounds, poseChanged} or null. */
    public static Object[] tickRagdoll(Object rag, Entity mob) throws ReflectiveOperationException {
        Object step = mTick.invoke(rag, mob);
        if (step == null) return null;
        return new Object[]{stepCenter.invoke(step), stepBounds.invoke(step), stepPose.invoke(step)};
    }

    public static CompoundTag encodePose(Object rag, Vec3 center) throws ReflectiveOperationException { return (CompoundTag) mEncode.invoke(rag, center); }

    public static boolean ragdollSleeping(Object rag) throws ReflectiveOperationException { return fSleeping.getBoolean(rag); }

    public static void wakeRagdoll(Object rag) throws ReflectiveOperationException { mWake.invoke(rag); }

    /** The whole ragdoll moved by (dx, dy, dz) (to get it out of a wall): its own pose, put back somewhere else. */
    public static void shiftRagdoll(Object rag, Vec3 center, double dx, double dy, double dz) throws ReflectiveOperationException {
        CompoundTag pose = (CompoundTag) mEncode.invoke(rag, center);
        mApply.invoke(rag, pose, center.add(dx, dy, dz));
    }



    /** The corpse PixelGore made for a zombie that died as a ragdoll takes over that very ragdoll: it goes on from the pose the body had. */
    public static boolean giveRagdollToCorpse(Entity corpse, Object rag) {
        try {
            if (!initLying() || !artField.getDeclaringClass().isInstance(corpse)) return false;
            artField.set(corpse, rag);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.error("[fakedeath] could not give the ragdoll to the corpse: {}", e.toString());
            return false;
        }
    }

    public static boolean isCorpse(Entity e) {
        try { return initLying() && artField.getDeclaringClass().isInstance(e); } catch (RuntimeException ex) { return false; }
    }

    // ------------------------------------------------------------------------------------------ a living zombie's own ragdoll
    /** Part rotations and positions of a ragdoll, by part name, as its transforms are right now. */
    public static final class RagPose {
        public final Map<String, Quaternionf> rot = new java.util.HashMap<>();
        public final Map<String, Vec3> pos = new java.util.HashMap<>();
    }

    public static RagPose poseOf(Object rag) throws ReflectiveOperationException {
        RagPose p = new RagPose();
        if (!initLying()) return p;
        for (Map.Entry<?, ?> en : ((Map<?, ?>) lyTransforms.invoke(rag)).entrySet()) {
            String n = ((Enum<?>) en.getKey()).name();
            Object t = en.getValue();
            if (t == null) continue;
            p.rot.put(n, new Quaternionf((Quaternionf) lyRot.invoke(t)));
            p.pos.put(n, (Vec3) lyTrans.invoke(t));
        }
        return p;
    }

    /**
     * The pose of a ragdoll that was built from a zombie standing at known yaw (a fake death): how every part has turned since the
     * ragdoll was made (rotation now * rotation then^-1) applied to the standing directions the zombie had (arms and legs hang down,
     * the torso and head stand up, it faces its yaw). No reference body, no positions of parts are needed.
     */
    public static Lying measureFromCreation(Entity mob, Object rag, RagPose ref, float yaw, float sc, boolean forceFront) {
        try {
            RagPose cur = poseOf(rag);
            String[] all = {"HEAD", "TORSO", "RIGHT_ARM", "LEFT_ARM", "RIGHT_LEG", "LEFT_LEG"};
            Map<String, Quaternionf> d = new java.util.HashMap<>();
            for (String n : all) {
                if (cur.rot.get(n) != null && ref.rot.get(n) != null) d.put(n, new Quaternionf(cur.rot.get(n)).mul(new Quaternionf(ref.rot.get(n)).invert()));
            }
            Quaternionf dt = d.get("TORSO");
            if (dt == null) { ZombieAIMod.LOGGER.error("[undread] ragdoll pose read failed: no torso in the ragdoll (parts {})", cur.rot.keySet()); return null; }
            double yr0 = Math.toRadians(yaw);
            org.joml.Vector3f up = new org.joml.Vector3f(0.0F, 1.0F, 0.0F), dn = new org.joml.Vector3f(0.0F, -1.0F, 0.0F);
            org.joml.Vector3f frS = new org.joml.Vector3f((float) -Math.sin(yr0), 0.0F, (float) Math.cos(yr0));
            org.joml.Vector3f sdS = new org.joml.Vector3f((float) Math.cos(yr0), 0.0F, (float) Math.sin(yr0));   // left minus right
            org.joml.Vector3f lg = dt.transform(new org.joml.Vector3f(up));
            org.joml.Vector3f frA = dt.transform(new org.joml.Vector3f(frS)), sdA = dt.transform(new org.joml.Vector3f(sdS));   // (replaced by the positions below when they are known)

            // Face up or down is also read from where the parts ARE (the head against the legs, the left arm against the right): if the
            // rotations and the positions disagree the positions win (a zombie lying on its stomach must never be taken for one on its back)
            Vec3 pHead = cur.pos.get("HEAD"), pTorso = cur.pos.get("TORSO");
            Vec3 pLegs = mid(cur.pos, "RIGHT_LEG", "LEFT_LEG");
            Vec3 pLA = cur.pos.get("LEFT_ARM"), pRA = cur.pos.get("RIGHT_ARM"), rLA = ref.pos.get("LEFT_ARM"), rRA = ref.pos.get("RIGHT_ARM");
            Vec3 top = pHead != null ? pHead : pTorso;
            Vec3 bottom = pLegs != null ? pLegs : (pHead != null ? pTorso : null);
            boolean fromPositions = false;
            if (top != null && bottom != null && pLA != null && pRA != null && rLA != null && rRA != null && top.subtract(bottom).lengthSqr() > 0.04) {
                Vec3 sdRef = rLA.subtract(rRA);
                double hand = sdRef.x * Math.cos(yr0) + sdRef.z * Math.sin(yr0);   // which way the standing body's left arm lay against the zombie's left
                if (sdRef.lengthSqr() > 0.04 && Math.abs(hand) > 0.05) {
                    Vec3 upP = top.subtract(bottom).normalize();
                    Vec3 sdP = pLA.subtract(pRA).scale(hand >= 0.0 ? 1.0 : -1.0);
                    sdP = sdP.subtract(upP.scale(sdP.dot(upP)));
                    if (sdP.lengthSqr() > 1.0E-4) {
                        sdP = sdP.normalize();
                        Vec3 frP = sdP.cross(upP).normalize();
                        boolean downRot = frA.y < 0.0F, downPos = frP.y < 0.0;
                        if (downRot != downPos) {
                            ZombieAIMod.LOGGER.warn("[undread] rotations say face {}, the part positions say face {}: the positions are used", downRot ? "down" : "up", downPos ? "down" : "up");
                        }
                        lg = f3(upP); frA = f3(frP); sdA = f3(sdP);
                        fromPositions = true;
                    }
                }
            }
            Lying out = new Lying();
            out.down = frA.y < 0.0F;
            out.roll = (float) Math.max(-90.0, Math.min(90.0, -Math.toDegrees(Math.atan2(sdA.y, Math.abs(frA.y)))));
            if (forceFront) {
                out.down = true;
                out.roll = (float) Math.toDegrees(Math.atan2(-sdA.y, -frA.y));
            }
            out.yaw = yaw;
            if (Math.hypot(lg.x, lg.z) > 0.35) out.yaw = (float) Math.toDegrees(out.down ? Math.atan2(-lg.x, lg.z) : Math.atan2(lg.x, -lg.z));
            double yr = Math.toRadians(out.yaw);
            double rx = -Math.cos(yr), rz = -Math.sin(yr), bx = Math.sin(yr), bz = -Math.cos(yr);
            java.util.function.Function<org.joml.Vector3f, org.joml.Vector3f> toRig = v -> new org.joml.Vector3f((float) (v.x * rx + v.z * rz), v.y, (float) (v.x * bx + v.z * bz));
            org.joml.Vector3f lgR = toRig.apply(lg);
            float torso = (float) Math.toDegrees(Math.atan2(lgR.z, lgR.y));
            float[] l = new float[ProcPose.LIMB_VALUES];
            l[0] = torso;
            // head pitch from where its up points; limbs from where they point
            l[1] = d.get("HEAD") != null ? (float) Math.toDegrees(Math.atan2(toRig.apply(d.get("HEAD").transform(new org.joml.Vector3f(up))).z, toRig.apply(d.get("HEAD").transform(new org.joml.Vector3f(up))).y)) : torso;
            float[] aR = d.get("RIGHT_ARM") != null ? swing(toRig.apply(d.get("RIGHT_ARM").transform(new org.joml.Vector3f(dn))), false) : new float[]{0.0F, 0.0F};
            float[] aL = d.get("LEFT_ARM") != null ? swing(toRig.apply(d.get("LEFT_ARM").transform(new org.joml.Vector3f(dn))), false) : new float[]{0.0F, 0.0F};
            float[] lR = d.get("RIGHT_LEG") != null ? swing(toRig.apply(d.get("RIGHT_LEG").transform(new org.joml.Vector3f(dn)))) : null;
            float[] lL = d.get("LEFT_LEG") != null ? swing(toRig.apply(d.get("LEFT_LEG").transform(new org.joml.Vector3f(dn)))) : null;
            if (lR == null) lR = lL != null ? new float[]{lL[0], 7.0F} : new float[]{Math.signum(torso) * 90.0F, 7.0F};
            if (lL == null) lL = new float[]{lR[0], -7.0F};
            l[2] = aR[0]; l[3] = aL[0]; l[4] = aR[1]; l[5] = aL[1];
            l[6] = lR[0]; l[7] = lL[0]; l[8] = lR[1]; l[9] = lL[1];
            // the head turned on the neck (its own turn relative to the torso, about the neck)
            if (d.get("HEAD") != null) {
                Quaternionf rel = new Quaternionf(dt).invert().mul(d.get("HEAD"));
                org.joml.Vector3f[] axis = {new org.joml.Vector3f((float) -Math.cos(yr0), 0.0F, (float) -Math.sin(yr0)), new org.joml.Vector3f(0.0F, 1.0F, 0.0F),
                        new org.joml.Vector3f((float) Math.sin(yr0), 0.0F, (float) -Math.cos(yr0))};
                float[][] rm = new float[3][3];
                for (int j = 0; j < 3; j++) {
                    org.joml.Vector3f v = rel.transform(new org.joml.Vector3f(axis[j]));
                    for (int i = 0; i < 3; i++) rm[i][j] = axis[i].dot(v);
                }
                l[10] = Math.max(-80.0F, Math.min(80.0F, eulerZXY(rm)[1]));
            }
            for (int i = 0; i < l.length; i++) l[i] = Math.max(-178.0F, Math.min(178.0F, l[i]));
            out.limbs = l;
            // the hips: where the torso's centre is, back by where the hips are on a standing torso (0.375 below its centre), turned with the torso
            Vec3 ta = cur.pos.get("TORSO");
            if (ta != null) {
                org.joml.Vector3f off = dt.transform(new org.joml.Vector3f(0.0F, (float) (0.375 * sc), 0.0F));
                out.hip = new Vec3(ta.x - off.x, ta.y - off.y, ta.z - off.z);
            }
            ZombieAIMod.LOGGER.info("[undread] ragdoll read (own ragdoll, {}): face {}, roll {}, torso {} head {} arms {}/{} legs {}/{}, body yaw {}, hips {}",
                    fromPositions ? "face from positions" : "face from rotations", out.down ? "down" : "up", Math.round(out.roll), Math.round(l[0]), Math.round(l[1]), Math.round(l[2]), Math.round(l[3]), Math.round(l[6]), Math.round(l[7]),
                    Math.round(out.yaw), out.hip == null ? "unknown" : String.format("%.2f %.2f %.2f", out.hip.x, out.hip.y, out.hip.z));
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.error("[undread] ragdoll pose read failed: {}", e.toString());
            return null;
        }
    }

    // ------------------------------------------------------------------------------------------ reading the ragdoll
    /** Rotation (and, when the source has it, position) of every part of the ragdoll, by part name. */
    private static final class Snap {
        final Map<String, Quaternionf> rot = new java.util.HashMap<>();
        final Map<String, Vec3> pos = new java.util.HashMap<>();
        String source = "none";
    }

    private static boolean rawLogged;

    /**
     * The ragdoll as it lies now. First choice is the live simulation (rotations AND positions). When the corpse no longer holds
     * a simulation (PixelGore lets go of it once it has settled, or the simulation lives on the client) the pose that is synced to
     * the clients is used instead (rotations only): the get-up must start from the real pose either way, never from a tidy one.
     */
    private static Object givenRagdoll;   // set while a living zombie's own ragdoll is measured (single threaded: server thread)

    private static Snap snapshot(Entity corpse, String[] names) throws ReflectiveOperationException {
        Snap sn = new Snap();
        if (initLying()) {
            Object rag = givenRagdoll != null ? givenRagdoll : artField.get(corpse);
            if (rag != null) {
                for (Map.Entry<?, ?> en : ((Map<?, ?>) lyTransforms.invoke(rag)).entrySet()) {
                    String n = ((Enum<?>) en.getKey()).name();
                    sn.rot.put(n, new Quaternionf((Quaternionf) lyRot.invoke(en.getValue())));
                    sn.pos.put(n, (Vec3) lyTrans.invoke(en.getValue()));
                }
                if (!sn.rot.isEmpty()) { sn.source = "live ragdoll"; return sn; }
            }
        }
        if (poseAccessor == null && !init()) return sn;
        CompoundTag tag = corpse.getEntityData().get(poseAccessor);
        int mask = tag.getInt("Mask");
        int[] d = tag.getIntArray("Data");
        if (!rawLogged) {
            rawLogged = true;
            ZombieAIMod.LOGGER.info("[undread] synced ragdoll pose: mask {} data ints {} first part {}", Integer.toBinaryString(mask), d.length,
                    d.length >= 7 ? java.util.Arrays.toString(java.util.Arrays.copyOf(d, 7)) : "-");
        }
        // PixelGore (CorpseRagdoll.encodePose): one slot of 7 ints per body part, at ordinal * 7, whether the part is set or not:
        // position relative to the ragdoll centre * 4096 (x, y, z), then the rotation * 32767 (x, y, z, w). The centre is the corpse's position.
        int count = 0;
        for (String n : names) if (n != null) count++;
        boolean indexed = d.length >= count * 7;
        Vec3 centre = corpse.position();
        int k = 0;
        for (int i = 0; i < 16; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int off = indexed ? i * 7 : k;
            k += 7;
            if (off + 7 > d.length || i >= names.length || names[i] == null) continue;
            Quaternionf q = new Quaternionf(d[off + 3] / 32767.0F, d[off + 4] / 32767.0F, d[off + 5] / 32767.0F, d[off + 6] / 32767.0F);
            if (q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w > 1.0E-4F) {
                sn.rot.put(names[i], q.normalize());
                sn.pos.put(names[i], centre.add(d[off] / 4096.0, d[off + 1] / 4096.0, d[off + 2] / 4096.0));
            }
        }
        if (!sn.rot.isEmpty()) sn.source = "synced pose";
        return sn;
    }

    private static org.joml.Vector3f dirOf(Snap sn, Map<String, Quaternionf> refQ, String part, org.joml.Vector3f worldDir) {
        org.joml.Vector3f local = new Quaternionf(refQ.get(part)).invert().transform(new org.joml.Vector3f(worldDir));
        return new Quaternionf(sn.rot.get(part)).transform(local);
    }

    /**
     * R = Rz(roll) * Rx(pitch) * Ry(yaw), the order the get-up rig draws the head in: {pitch, yaw, roll} in degrees. At the gimbal
     * (head pointing straight up / down in the rig) the turn is all given to the yaw, which looks the same.
     */
    static float[] eulerZXY(float[][] r) {
        float ca = (float) Math.hypot(r[2][0], r[2][2]);
        float pitch = (float) Math.toDegrees(Math.atan2(r[2][1], ca));
        float yaw, roll;
        if (ca < 0.05F) {
            roll = 0.0F;
            yaw = (float) Math.toDegrees(Math.atan2(r[0][2], r[0][0]));
        } else {
            yaw = (float) Math.toDegrees(Math.atan2(-r[2][0], r[2][2]));
            roll = (float) Math.toDegrees(Math.atan2(-r[0][1], r[1][1]));
        }
        return new float[]{pitch, yaw, roll};
    }

    /**
     * Everything the get-up needs to start from the REAL pose of the ragdoll: whether it lies on its back or stomach, how far it is
     * turned onto its side, which way its body points (the zombie is turned to match, so nothing swings round at the start),
     * where its torso, head, arms and legs are (each may be in any odd position), how the head is turned on the neck, and where
     * the hips are (the zombie is put there, not where the corpse entity happens to be). null = unknown.
     */
    public static Lying measure(Entity corpse, Object body, double groundY, float restYaw) { return measure(corpse, body, groundY, restYaw, false); }

    /** forceFront: a body that cannot push with its legs always gets up from the stomach: one that lies on its back is described as a stomach body rolled over (roll about 180). */
    /** The same for a living zombie that has its own ragdoll (fake death): rag is that ragdoll. */
    public static Lying measureRagdoll(Entity mob, Object body, Object rag, double groundY, float restYaw, boolean forceFront) {
        givenRagdoll = rag;
        try { return measure(mob, body, groundY, restYaw, forceFront); } finally { givenRagdoll = null; }
    }

    public static Lying measure(Entity corpse, Object body, double groundY, float restYaw, boolean forceFront) {
        try {
            if (body != null && init() && initLying()) {
                Quaternionf yq = (Quaternionf) yawRot.invoke(null, restYaw);
                Object standing = ctor.newInstance(body, new Vec3(corpse.getX(), groundY + 0.98, corpse.getZ()), yq, Vec3.ZERO, 0.0, false);
                Object stMap = transforms.invoke(standing);
                Map<String, Object> ref = byName(stMap);
                String[] names = new String[16];
                for (Map.Entry<?, ?> en : ((Map<?, ?>) stMap).entrySet()) {
                    Enum<?> key = (Enum<?>) en.getKey();
                    if (key.ordinal() < 16) names[key.ordinal()] = key.name();
                }
                Snap sn = snapshot(corpse, names);
                Lying out = fromSnapshot(corpse, body, groundY, restYaw, sn, ref, forceFront);
                if (out != null) return out;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            ZombieAIMod.LOGGER.warn("[undread] could not read the ragdoll of the corpse: {}", e.toString());
        }
        // The ragdoll cannot be read at all: PixelGore's own idea of how the body fell (no limbs: the get-up starts tidy).
        float[] base = lying(corpse, body, groundY, restYaw);
        if (base == null) return null;
        Lying out = new Lying();
        out.down = base[0] > 0.5F;
        out.roll = base[1];
        if (forceFront && !out.down) { out.down = true; out.roll = 180.0F; }
        out.yaw = restYaw;
        ZombieAIMod.LOGGER.error("[undread] RAGDOLL POSE NOT AVAILABLE: the get-up starts from a TIDY pose, not the death pose (face {}, roll {})", out.down ? "down" : "up", Math.round(out.roll));
        return out;
    }

    private static boolean fail(String why) {
        ZombieAIMod.LOGGER.error("[undread] ragdoll pose read failed: {}", why);
        return false;
    }

    private static Vec3 mid(Map<String, Vec3> p, String a, String b) {
        Vec3 x = p.get(a), y = p.get(b);
        if (x != null && y != null) return x.add(y).scale(0.5);
        return x != null ? x : y;
    }

    private static org.joml.Vector3f f3(Vec3 v) { return new org.joml.Vector3f((float) v.x, (float) v.y, (float) v.z); }

    /** The body's own axes from the positions of its parts alone: up (legs -> head), side (left arm - right arm), front. No reference pose is needed. */
    private static Vec3[] axes(Map<String, Vec3> p, double handed) {
        Vec3 bottom = mid(p, "RIGHT_LEG", "LEFT_LEG");
        Vec3 top = p.get("HEAD") != null ? p.get("HEAD") : p.get("TORSO");
        if (bottom == null || top == null || top.subtract(bottom).lengthSqr() < 1.0E-4) {
            if (p.get("HEAD") != null && p.get("TORSO") != null) { bottom = p.get("TORSO"); top = p.get("HEAD"); } else return null;
        }
        Vec3 up = top.subtract(bottom).normalize();
        Vec3 sd = null;
        if (p.get("RIGHT_ARM") != null && p.get("LEFT_ARM") != null) sd = p.get("LEFT_ARM").subtract(p.get("RIGHT_ARM"));
        else if (p.get("RIGHT_LEG") != null && p.get("LEFT_LEG") != null) sd = p.get("LEFT_LEG").subtract(p.get("RIGHT_LEG"));
        if (sd == null) return null;
        sd = sd.scale(handed);
        sd = sd.subtract(up.scale(sd.dot(up)));
        if (sd.lengthSqr() < 1.0E-6) return null;
        sd = sd.normalize();
        return new Vec3[]{sd, up, sd.cross(up).normalize()};   // side, up, front
    }

    private static Vec3 local(Vec3[] ax, Vec3 v) { return new Vec3(v.dot(ax[0]), v.dot(ax[1]), v.dot(ax[2])); }

    private static Vec3 world(Vec3[] ax, Vec3 l) { return ax[0].scale(l.x).add(ax[1].scale(l.y)).add(ax[2].scale(l.z)); }

    /**
     * Reads the pose from where the parts ARE (positions only, no reference body, no rotation conventions). Parts that are gone
     * (shot off: PixelGore builds no segment for an empty part) are left tidy; only the torso has to be there.
     */
    private static Lying fromSnapshot(Entity corpse, Object body, double groundY, float restYaw, Snap sn, Map<String, Object> ref, boolean forceFront)
            throws ReflectiveOperationException {
        String[] all = {"HEAD", "TORSO", "RIGHT_ARM", "LEFT_ARM", "RIGHT_LEG", "LEFT_LEG"};
        Map<String, Vec3> ps = new java.util.HashMap<>(), pa = new java.util.HashMap<>();
        StringBuilder missing = new StringBuilder();
        for (String n : all) {
            if (ref.get(n) != null && sn.pos.get(n) != null) { ps.put(n, (Vec3) lyTrans.invoke(ref.get(n))); pa.put(n, sn.pos.get(n)); }
            else missing.append(n).append(' ');
        }
        if (ps.get("TORSO") == null) { fail("no torso (source " + sn.source + ", read parts " + sn.pos.keySet() + ")"); return null; }
        if (missing.length() > 0) ZombieAIMod.LOGGER.info("[undread] parts missing from the ragdoll (left tidy): {}", missing);

        // left / right: PixelGore's body may be mirrored; settle it against where a zombie of this yaw looks (standing body, upright)
        Vec3[] axS = axes(ps, 1.0), axA;
        if (axS == null) { fail("cannot find the body axes of the standing body (parts " + ps.keySet() + ")"); return null; }
        double yrs = Math.toRadians(restYaw);
        double handed = 1.0;
        if (Math.abs(axS[1].y) > 0.5) handed = axS[2].x * -Math.sin(yrs) + axS[2].z * Math.cos(yrs) < 0.0 ? -1.0 : 1.0;
        axS = axes(ps, handed);
        axA = axes(pa, handed);
        if (axS == null || axA == null) { fail("cannot find the body axes of the lying body (parts " + pa.keySet() + ")"); return null; }
        if (axS[1].y < 0.5) ZombieAIMod.LOGGER.warn("[undread] the reference body is not upright (up y = {}): left/right unverified", axS[1].y);

        Lying out = new Lying();
        Vec3 frA = axA[2], sdA = axA[0], lg = axA[1];
        out.down = frA.y < 0.0;
        out.roll = (float) Math.max(-90.0, Math.min(90.0, -Math.toDegrees(Math.atan2(sdA.y, Math.abs(frA.y)))));
        if (forceFront) {
            out.down = true;   // head to the front; a body that lies on its back is this body rolled over (about 180 degrees)
            out.roll = (float) Math.toDegrees(Math.atan2(-sdA.y, -frA.y));
        }
        out.yaw = restYaw;
        if (Math.hypot(lg.x, lg.z) > 0.35) out.yaw = (float) Math.toDegrees(out.down ? Math.atan2(-lg.x, lg.z) : Math.atan2(lg.x, -lg.z));
        double yr = Math.toRadians(out.yaw);
        double rx = -Math.cos(yr), rz = -Math.sin(yr), bx = Math.sin(yr), bz = -Math.cos(yr);
        java.util.function.Function<Vec3, org.joml.Vector3f> toRig = v -> new org.joml.Vector3f((float) (v.x * rx + v.z * rz), (float) v.y, (float) (v.x * bx + v.z * bz));

        // every limb: where its centre is relative to the torso, in the body's own axes, against where it is when standing; the
        // joint it hangs from is half a limb along its standing direction (arms, legs hang down; the head stands on the neck)
        Vec3 ts = ps.get("TORSO"), ta = pa.get("TORSO");
        float[] l = new float[ProcPose.LIMB_VALUES];
        l[0] = (float) Math.toDegrees(Math.atan2(toRig.apply(lg).z, toRig.apply(lg).y));
        float[][] limb = new float[6][];
        String[] names = {"HEAD", null, "RIGHT_ARM", "LEFT_ARM", "RIGHT_LEG", "LEFT_LEG"};
        StringBuilder dbg = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            String n = names[i];
            if (n == null || ps.get(n) == null) continue;
            Vec3 cs = local(axS, ps.get(n).subtract(ts));
            Vec3 ca = local(axA, pa.get(n).subtract(ta));
            Vec3 joint = n.equals("HEAD") ? cs.add(0.0, -0.25, 0.0) : cs.add(0.0, 0.375, 0.0);
            Vec3 d = ca.subtract(joint);
            dbg.append(n).append(" standing local ").append(String.format("(%.2f %.2f %.2f)", cs.x, cs.y, cs.z)).append("; ");
            if (d.lengthSqr() < 0.0036) continue;   // on top of its joint: nothing to read
            org.joml.Vector3f r = toRig.apply(world(axA, d.normalize()));
            if (n.equals("HEAD")) limb[0] = new float[]{(float) Math.toDegrees(Math.atan2(r.z, r.y))};
            else if (n.endsWith("_ARM")) limb[i] = swing(r, false);
            else limb[i] = swing(r);
        }
        ZombieAIMod.LOGGER.info("[undread] standing reference: {}", dbg);
        l[1] = limb[0] != null ? limb[0][0] : l[0];
        float[] aR = limb[2] != null ? limb[2] : new float[]{0.0F, 0.0F}, aL = limb[3] != null ? limb[3] : new float[]{0.0F, 0.0F};
        float[] lR = limb[4], lL = limb[5];
        if (lR == null) lR = lL != null ? new float[]{lL[0], 7.0F} : new float[]{Math.signum(l[0]) * 90.0F, 7.0F};
        if (lL == null) lL = new float[]{lR[0], -7.0F};
        l[2] = aR[0]; l[3] = aL[0]; l[4] = aR[1]; l[5] = aL[1];
        l[6] = lR[0]; l[7] = lL[0]; l[8] = lR[1]; l[9] = lL[1];
        for (int i = 0; i < l.length; i++) l[i] = Math.max(-178.0F, Math.min(178.0F, l[i]));
        out.limbs = l;

        // the hips: where a standing body's hips are relative to its torso, carried over to the torso as it lies
        Vec3 hs = new Vec3(corpse.getX(), groundY + RisePose.LEG, corpse.getZ());
        out.hip = ta.add(world(axA, local(axS, hs.subtract(ts))));
        ZombieAIMod.LOGGER.info("[undread] ragdoll read from {}: face {}, roll {}, torso {} head {} arms {}/{} legs {}/{}, body yaw {}, hips {} (corpse at {})",
                sn.source, out.down ? "down" : "up", Math.round(out.roll), Math.round(l[0]), Math.round(l[1]), Math.round(l[2]), Math.round(l[3]),
                Math.round(l[6]), Math.round(l[7]), Math.round(out.yaw), String.format("%.2f %.2f %.2f", out.hip.x, out.hip.y, out.hip.z), corpse.position());
        return out;
    }
}
