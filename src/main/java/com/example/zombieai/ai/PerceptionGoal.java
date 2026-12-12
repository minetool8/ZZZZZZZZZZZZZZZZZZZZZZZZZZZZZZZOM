package com.example.zombieai.ai;

import com.example.zombieai.config.ZombieAIConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * Replaces vanilla player targeting (which follows players through walls).
 *
 *  VISION  : zombies are BLIND. A player is only seen within 1 block and with a clear ray.
 *            Done every 3rd tick, each zombie on its own phase, so the server never does it all at once.
 *  HEARING : the real sense. Never sets a target. SoundBroadcaster / SoundRedirect / ShoutGroan push sounds in
 *            through hear(). Every sound has a NoiseKind (priority): a zombie always goes to the higher
 *            priority noise, even if a lower one is closer. Same priority: the closer source wins.
 *            Nothing is polled here, so hearing costs nothing per zombie.
 *  ALERT   : a zombie hurt by a player it cannot see calls nearby zombies to gather.
 *
 *  PRIORITY (see NoiseKind): gunshot > shout > radio/speaker > normal talking (= sprinting) > walking / whisper.
 */
public class PerceptionGoal extends Goal {
    /** Vision checks run every N ticks per zombie (staggered by entity id). */
    private static final int SIGHT_INTERVAL = 3;

    private static final UUID CHASE_SPEED_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e06");
    private static final UUID RAGE_SPEED_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e05");

    /** The scream: 2 s hold, the scream itself (config), 2 s hold. */
    public static final int SCREAM_PRE = 40;
    public static final int SCREAM_POST = 40;
    private int screamTotal = SCREAM_PRE + SCREAM_POST + 94;
    private static final String HIT_KEY = "zombieai_hit_rolled";

    private final Mob mob;

    // ---- grudge (hit by a player) and scream state
    private UUID grudgeId;
    private int grudgeUntil;
    private int lastGrudgeRefresh = -1000;
    private int screamLeft;

    /** Tick (this goal's own counter) until which the zombie is enraged by a shout; 0 = calm. */
    private int rageUntil;
    private int ticks;
    private int unseenTicks;
    private Vec3 lastSeenPos;
    private int handledHurtStamp;

    private Vec3 investigatePos;
    /** Where the zombie really walks to (ground beneath a high sound); null = same as investigatePos. */
    private Vec3 approachPos;
    private int investigateExpiry;
    private int lastInvestigateUpdate = -1000;
    private Vec3 investigateCenter;
    private double investigateJitter;
    private int investigateRetries;

    private LivingEntity lastTarget;
    /** The player target we chose ourselves (sight, blood, retaliation). Anything else was set by another mod. */
    private Player ownedTarget;
    /** Tick until which this zombie is "awake" (heard something recently) and can use its eyes. */
    private int awakeUntil;
    /** What kind of noise the zombie is walking to (null = last seen position / pack alert / nothing). */
    private NoiseKind currentKind;
    /** Effective distance (blocks, walls included) to that noise when it was last heard. */
    private double currentDist = Double.MAX_VALUE;
    private int lastSourceTick = -1000;

    private int firstHeard = -1;
    private int lastAudible = -1000;

    public PerceptionGoal(Mob mob) {
        this.mob = mob;
    }

    /** The PerceptionGoal of a zombie/husk, or null. */
    public static PerceptionGoal of(Mob m) {
        for (WrappedGoal w : m.targetSelector.getAvailableGoals()) {
            if (w.getGoal() instanceof PerceptionGoal g) return g;
        }
        return null;
    }

    @Override public boolean canUse() { return true; }
    @Override public boolean canContinueToUse() { return true; }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    public Vec3 investigatePos() { return investigatePos; }

    // ------------------------------------------------------------------- rage

    /**
     * Low partial blocks (snow layers, slabs, carpets, ...) are walked over like ground: while one is next to the
     * zombie its step height is a full block, so it glides over them without hopping, stalling or turning on the spot.
     */
    private void updateStepHeight() {
        net.minecraft.world.level.Level level = mob.level();
        net.minecraft.core.BlockPos base = mob.blockPosition();
        boolean low = false;
        for (int dx = -1; dx <= 1 && !low; dx++) {
            for (int dz = -1; dz <= 1 && !low; dz++) {
                net.minecraft.core.BlockPos pos = base.offset(dx, 0, dz);
                if (!level.hasChunkAt(pos)) continue;
                net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
                if (shape.isEmpty()) continue;
                double top = shape.max(net.minecraft.core.Direction.Axis.Y);
                if (top > 0.05 && top < 0.999) low = true;
            }
        }
        onLowBlocks = low;
        float want = low ? 1.0F : 0.6F;
        if (Math.abs(mob.maxUpStep() - want) > 0.01F) {
            mob.setMaxUpStep(want);
        }
    }

    private boolean onLowBlocks;
    /** True while a snow layer / slab / carpet-like block is next to the zombie. */
    public boolean onLowBlocks() { return onLowBlocks; }

    private boolean breaking;

    // ---- physical path cache (shared by UnstickGoal and RageBreakGoal)
    private List<Vec3> physPath;
    private Vec3 physGoal;
    private int physAt = -1000;
    private boolean physKnown;
    private boolean physNoRoute;

    /**
     * Makes sure a physical (collision-shape based) path search for this goal has been done recently.
     * @return false when the server's per-tick search budget is used up (try again later); true when
     *         {@link #physPath()} is valid (null there = really no walkable route).
     */
    public boolean physicalSearch(Vec3 goal) {
        return physicalSearch(goal, 40);
    }

    public boolean physicalSearch(Vec3 goal, int maxAge) {
        if (physKnown && ticks - physAt < maxAge && physGoal != null && physGoal.distanceToSqr(goal) < 9.0) return true;
        if (!PhysicalPath.tryBudget(mob.level().getGameTime())) return false;
        PhysicalPath.Result r = PhysicalPath.find(mob, goal);
        physPath = r.path;
        physNoRoute = r.noRoute;
        physGoal = goal;
        physAt = ticks;
        physKnown = true;
        return true;
    }
    public List<Vec3> physPath() { return physPath; }
    /** True only when the physical search covered everything reachable and found no way to the goal. */
    public boolean physNoRoute() { return physNoRoute; }
    /** RageBreakGoal reports every tick it is digging: the zombie must not give up on its goal meanwhile. */
    public void markBreaking(boolean b) {
        breaking = b;
        if (b && investigatePos != null) {
            investigateExpiry = ticks + ZombieAIConfig.INVESTIGATE_TIMEOUT_TICKS.get();
        }
    }
    public boolean isBreaking() { return breaking; }

    /** UnstickGoal reports every tick it is walking its own (multi-floor) route: the zombie must not give up meanwhile. */
    private boolean routing;
    public void markRouting(boolean b) {
        routing = b;
        if (b && investigatePos != null) {
            investigateExpiry = ticks + ZombieAIConfig.INVESTIGATE_TIMEOUT_TICKS.get();
        }
    }
    public boolean isRouting() { return routing; }

    /** UnstickGoal searched the whole reachable area and found no way to this goal (other floor): "really unreachable". */
    private Vec3 noFloorRouteGoal;
    private int noFloorRouteAt = -1000;
    public void setNoFloorRoute(Vec3 goal) { noFloorRouteGoal = goal; noFloorRouteAt = ticks; }
    public void clearNoFloorRoute() { noFloorRouteGoal = null; }
    public boolean noFloorRoute(Vec3 goal) {
        return noFloorRouteGoal != null && ticks - noFloorRouteAt < 400 && noFloorRouteGoal.distanceToSqr(goal) < 36.0;
    }

    public int now() { return ticks; }

    public boolean isScreamLocked() { return screamLock && investigatePos != null; }

    private int lastRedirect = -1000;

    /**
     * Smarter than digging: a zombie that is stuck on its way to a sound but has a walkable route to a player
     * (the one who made the noise, or anybody near) goes for that player instead.
     * @return true when it redirected
     */
    public boolean tryRedirectToReachablePlayer() {
        if (!(mob.level() instanceof ServerLevel level) || grudgeActive() || screamLock || mob.getTarget() != null) return false;
        if (ticks - lastRedirect < 40) return false;
        lastRedirect = ticks;
        List<Player> near = new java.util.ArrayList<>();
        for (Player p : level.players()) {
            if (p.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) && mob.distanceToSqr(p) <= 48.0 * 48.0) {
                near.add(p);
            }
        }
        near.sort(java.util.Comparator.comparingDouble(mob::distanceToSqr));
        for (int i = 0; i < Math.min(3, near.size()); i++) {
            if (!PhysicalPath.tryBudget(level.getGameTime())) return false;
            Player p = near.get(i);
            net.minecraft.world.level.pathfinder.Path path = mob.getNavigation().createPath(p.blockPosition(), 1);
            if (path != null && path.canReach()) {
                startInvestigate(p.position());   // a way exists: no digging, go there
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ aggression meter

    private static final UUID AGGRESSION_UUID = UUID.fromString("5d0b6f3a-7a53-4f1e-9a41-3c1f0a6b7e08");
    private static final String DAMAGE_KEY = "zombieai_damage_taken";

    /** The more damage the zombie has taken, the faster it gets (at most aggressionMax, +20%). Saved with the zombie. */
    public void addAggression(float damage) {
        if (!ZombieAIConfig.AGGRESSION_ENABLED.get() || damage <= 0.0F) return;
        CompoundTag tag = mob.getPersistentData();
        tag.putFloat(DAMAGE_KEY, tag.getFloat(DAMAGE_KEY) + damage);
        syncAggression();
    }

    /** Extra speed from the meter, 0 .. aggressionMax. */
    public double aggressionBonus() {
        if (!ZombieAIConfig.AGGRESSION_ENABLED.get()) return 0.0;
        double full = Math.max(1.0, mob.getMaxHealth() * ZombieAIConfig.AGGRESSION_FULL_FRACTION.get());
        double frac = Math.min(1.0, mob.getPersistentData().getFloat(DAMAGE_KEY) / full);
        return frac * ZombieAIConfig.AGGRESSION_MAX.get();
    }

    private void syncAggression() {
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        double bonus = aggressionBonus();
        AttributeModifier cur = speed.getModifier(AGGRESSION_UUID);
        if (bonus < 0.001) {
            if (cur != null) speed.removeModifier(AGGRESSION_UUID);
            return;
        }
        if (cur == null || Math.abs(cur.getAmount() - bonus) > 0.002) {
            speed.removeModifier(AGGRESSION_UUID);
            speed.addTransientModifier(new AttributeModifier(AGGRESSION_UUID, "zombieai aggression", bonus,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    public boolean isEnraged() { return rageUntil > 0 && ticks <= rageUntil; }

    /** Heard a shout: +speed (transient attribute) and faster block breaking (read by RageBreakGoal). */
    private boolean rageFromScream;
    private Vec3 screamOrigin;

    private void enrage() {
        rageFromScream = false;   // a shout's rage is not cancelled by reaching a screamer
        enrageFor(ZombieAIConfig.RAGE_SECONDS.get());
    }

    private void enrageFor(int seconds) {
        if (!ZombieAIConfig.RAGE_ENABLED.get()) return;
        rageUntil = Math.max(rageUntil, ticks + seconds * 20);
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(RAGE_SPEED_UUID) == null) {
            speed.addTransientModifier(new AttributeModifier(RAGE_SPEED_UUID, "zombieai rage",
                    ZombieAIConfig.RAGE_SPEED_BONUS.get(), AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    private void calm() {
        rageFromScream = false;
        rageUntil = 0;
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(RAGE_SPEED_UUID);
    }
    // ------------------------------------------------------- grudge + scream

    public boolean grudgeActive() { return grudgeId != null && ticks <= grudgeUntil; }
    public boolean isScreaming() { return screamLeft > 0; }
    public int screamLeft() { return screamLeft; }
    public int screamTotal() { return screamTotal; }
    private int screamVariant;
    public int screamVariant() { return screamVariant; }
    public int screamElapsed() { return screamTotal - screamLeft; }
    public void screamStep() { if (screamLeft > 0) screamLeft--; }

    /** Starts the scream animation (ScreamGoal plays it and calls the pack when the scream breaks out). */
    public void startScream() {
        startScream(true);
    }

    /** @param callsPack false = animation and sound only, nobody is called (used by /zombieai testscream quiet) */
    public void startScream(boolean callsPack) {
        if (screamLeft <= 0) {
            screamVariant = mob.getRandom().nextInt(com.example.zombieai.ModSounds.SCREAMS.size());
            int len;
            if (ZombieAIConfig.SCREAM_TICKS_OVERRIDE.get() > 0) {
                len = ZombieAIConfig.SCREAM_TICKS_OVERRIDE.get();
            } else if (ZombieAIConfig.SCREAM_PLAY_ALL.get()) {
                len = java.util.Arrays.stream(com.example.zombieai.ModSounds.SCREAM_LENGTH_TICKS).max().orElse(80);
            } else {
                len = com.example.zombieai.ModSounds.SCREAM_LENGTH_TICKS[screamVariant];
            }
            screamTotal = SCREAM_PRE + len + SCREAM_POST;
            screamLeft = screamTotal;
            screamCallsPack = callsPack;
        }
    }

    private boolean screamCallsPack = true;

    /** Called by ScreamGoal: every zombie within screamRadius is driven to this zombie. */
    public void callPack() {
        if (!screamCallsPack || !(mob.level() instanceof ServerLevel level)) return;
        double radius = ZombieAIConfig.SCREAM_RADIUS.get();
        Vec3 center = mob.position();
        List<Zombie> others = level.getEntitiesOfClass(Zombie.class, mob.getBoundingBox().inflate(radius),
                m -> m != mob && m.isAlive() && ZombieScale.applies(m));
        List<Zombie> called = new java.util.ArrayList<>();
        for (Zombie other : others) {
            if (other.distanceToSqr(mob) > radius * radius) continue;
            PerceptionGoal g = of(other);
            if (g != null) {
                g.receiveScream(center);
                called.add(other);
            }
        }
        // The called zombies answer with growls, just like they do for a player's shout.
        ShoutGroan.answerScream(level, center, called, radius);
    }

    /** True while this zombie is on its way to a scream: only a player SHOUT can change that. */
    private boolean screamLock;

    /**
     * Heard a scream: the zombie gets enraged (+25% speed, faster block breaking) and goes to the screamer no
     * matter what it was doing (investigating, searching, idle, even hunting a grudge). Other sounds are ignored
     * on the way; only a player shout redirects it. A player right next to it is still fought.
     */
    public void receiveScream(Vec3 center) {
        if (isScreaming()) return;
        enrageFor(ZombieAIConfig.SCREAM_RAGE_SECONDS.get());
        rageFromScream = true;
        screamOrigin = center;
        LivingEntity t = mob.getTarget();
        double nr = ZombieAIConfig.NOTICE_RADIUS.get();
        if (t instanceof Player && mob.distanceToSqr(t) <= nr * nr) return;
        if (t != null) dropTarget();
        grudgeId = null;
        startInvestigateAround(center, 4.0);
        currentKind = NoiseKind.SHOUT;
        screamLock = true;
        investigateExpiry = ticks + 20 * 180;
        firstHeard = -1;
    }

    /**
     * A player damaged this zombie in any way (melee, arrow, gun, explosion...).
     *  - the FIRST hit it ever takes: hitScreamChance (30%) to scream and call the zombies around;
     *  - always: it hunts that player for grudgeSeconds, ignoring every sound.
     */
    public void onHurtByPlayer(ServerLevel level, Player p) {
        if (!EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) || !p.isAlive()) return;
        CompoundTag tag = mob.getPersistentData();
        if (!tag.getBoolean(HIT_KEY)) {
            tag.putBoolean(HIT_KEY, true);
            if (mob.getRandom().nextDouble() < ZombieAIConfig.HIT_SCREAM_CHANCE.get()) {
                startScream();
            }
        }
        grudgeId = p.getUUID();
        grudgeUntil = ticks + ZombieAIConfig.GRUDGE_SECONDS.get() * 20;
        lastGrudgeRefresh = -1000;
        if (mob.getTarget() != p) {
            if (PerceptionUtil.canSee(mob, p, Math.max(ZombieAIConfig.sight(), ZombieAIConfig.NOTICE_RADIUS.get()), false)) {
                setVisualTarget(p);
            } else if (mob.getTarget() != null) {
                dropTarget();   // it was after somebody else: now it wants the one that hit it
            }
        }
    }

    private void tickGrudge(ServerLevel level) {
        if (grudgeId == null) return;
        Player p = level.getPlayerByUUID(grudgeId);
        if (p == null || !p.isAlive() || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p)) {
            grudgeId = null;
            return;
        }
        if (mob.getTarget() == p) {   // in contact: the hunt keeps going
            grudgeUntil = ticks + ZombieAIConfig.GRUDGE_SECONDS.get() * 20;
            return;
        }
        if (ticks > grudgeUntil) {    // could not find him for grudgeSeconds
            grudgeId = null;
            if (mob.getRandom().nextDouble() < ZombieAIConfig.LOST_SCREAM_CHANCE.get()) {
                startScream();
            }
            return;
        }
        if (mob.getTarget() == null && mob.distanceTo(p) <= ZombieAIConfig.GRUDGE_TRACK_RANGE.get()) {
            boolean moved = investigatePos == null || p.position().distanceToSqr(investigatePos) > 36.0;
            if ((moved && ticks - lastGrudgeRefresh >= 10) || ticks - lastGrudgeRefresh >= 40) {
                lastGrudgeRefresh = ticks;
                startInvestigate(p.position());   // go straight for him, wherever he is
            }
        }
    }

    // ------------------------------------------------------------- search area

    private Vec3 searchCenter;
    private int searchUntil;

    public boolean isSearching() { return searchCenter != null && ticks <= searchUntil; }
    public Vec3 searchCenter() { return searchCenter; }
    private void endSearch() { searchCenter = null; }

    /** Walked to the sound (or could not get closer) and still sees nobody: search the area around the sound. */
    public void arrivedAtSound() {
        Vec3 center = investigateCenter != null ? investigateCenter : investigatePos;
        clearInvestigate();
        if (center != null && ZombieAIConfig.SEARCH_ENABLED.get() && mob.getTarget() == null && !grudgeActive()) {
            searchCenter = center;
            searchUntil = ticks + ZombieAIConfig.SEARCH_SECONDS.get() * 20;
            wake();
        }
    }

    // ------------------------------------------------------------ chase boost

    private int chaseTicks;
    private int chaseStage;

    /** Running after a player: +5%, +10% ... up to +25% speed. Back to normal speed once the player is lost. */
    private void tickChaseBoost() {
        if (!ZombieAIConfig.CHASE_BOOST_ENABLED.get()) {
            if (chaseStage != 0) applyChaseStage(0);
            return;
        }
        if (mob.getTarget() instanceof Player) {
            double step = ZombieAIConfig.CHASE_BOOST_STEP.get();
            int maxStage = step <= 0.0 ? 0 : (int) Math.round(ZombieAIConfig.CHASE_BOOST_MAX.get() / step);
            int every = Math.max(1, (int) (ZombieAIConfig.CHASE_BOOST_STEP_SECONDS.get() * 20));
            int stage = Math.min(maxStage, 1 + chaseTicks / every);
            chaseTicks++;
            if (stage != chaseStage) applyChaseStage(stage);
        } else if (chaseStage != 0 || chaseTicks != 0) {
            chaseTicks = 0;
            applyChaseStage(0);
        }
    }

    private void applyChaseStage(int stage) {
        chaseStage = stage;
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(CHASE_SPEED_UUID);
        if (stage > 0) {
            speed.addTransientModifier(new AttributeModifier(CHASE_SPEED_UUID, "zombieai chase boost",
                    stage * ZombieAIConfig.CHASE_BOOST_STEP.get(), AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    // ------------------------------------------------------------ touch

    /** A player whose hitbox touches the zombie's hitbox is noticed and attacked, sneaking or not. */
    private void touchAttack(ServerLevel level) {
        if (isScreaming()) return;
        LivingEntity cur = mob.getTarget();
        net.minecraft.world.phys.AABB box = null;
        for (Player p : level.players()) {
            if (p == cur || mob.distanceToSqr(p) > 16.0 || !p.isAlive() || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p)) continue;   // far players cannot touch it
            if (box == null) box = mob.getBoundingBox().inflate(0.1);
            if (!box.intersects(p.getBoundingBox()) || !mob.canAttack(p)) continue;
            setVisualTarget(p);
            return;
        }
    }

    // ------------------------------------------------------------ sneak scare

    /** A sneaking player right next to a zombie that does not see him: half roar, heard by that player only. */
    private void sneakScare(ServerLevel level) {
        double radius = ZombieAIConfig.SNEAK_SCARE_RADIUS.get();
        for (Player p : level.players()) {
            if (!(p instanceof ServerPlayer sp) || !p.isAlive() || !p.isCrouching()
                    || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p)) continue;
            if (mob.distanceToSqr(p) > radius * radius || !mob.hasLineOfSight(p)) continue;
            if (SneakScare.scare(sp, mob.position().add(0.0, mob.getEyeHeight(), 0.0))) {
                return;
            }
        }
    }

    // ---------------------------------------------------------- scream cancel

    /** The zombie died (or was removed) mid scream: stop the roar and growls for everybody nearby. */
    public void cancelScream() {
        if (screamLeft <= 0) return;
        screamLeft = 0;
        if (mob.level() instanceof ServerLevel level) {
            for (ServerPlayer sp : level.players()) {
                if (sp.distanceToSqr(mob) > 300.0 * 300.0) continue;
                for (var snd : com.example.zombieai.ModSounds.SCREAMS) {
                    sp.connection.send(new ClientboundStopSoundPacket(snd.get().getLocation(), SoundSource.HOSTILE));
                }
            }
        }
    }

    public boolean hasInvestigation() { return investigatePos != null; }
    public Vec3 approachPos() { return approachPos != null ? approachPos : investigatePos; }
    public void setApproachPos(Vec3 pos) { approachPos = pos; }
    public void clearInvestigate() {
        screamLock = false;
        investigatePos = null;
        approachPos = null;
        investigateCenter = null;
        currentKind = null;
        currentDist = Double.MAX_VALUE;
    }

    /** Idle (no target, nothing to investigate) while it is night/raining: stand still. */
    public boolean isFrozen() {
        return mob.getTarget() == null && investigatePos == null && !grudgeActive() && !isSearching()
                && PerceptionUtil.isStillTime(mob.level());
    }

    private void startInvestigate(Vec3 pos) {
        screamLock = false;
        endSearch();
        investigatePos = pos;
        approachPos = null;
        investigateCenter = null;
        investigateExpiry = ticks + ZombieAIConfig.INVESTIGATE_TIMEOUT_TICKS.get();
        wake();
        currentKind = null;
        currentDist = Double.MAX_VALUE;
        // Pathing to a far sound needs a bigger search range (only for this zombie, only while walking there).
        ZombieAIEvents.refreshFollowRange(mob, mob.position().distanceTo(pos) + 10.0);
    }

    /** Investigate a point randomly offset around the real sound source (zombies only know it approximately). */
    private void startInvestigateAround(Vec3 center, double jitter) {
        startInvestigate(jitterPoint(center, jitter));
        investigateCenter = center;
        investigateJitter = jitter;
        investigateRetries = 0;
    }

    private Vec3 jitterPoint(Vec3 center, double jitter) {
        double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
        double r = Math.sqrt(mob.getRandom().nextDouble()) * jitter;
        return new Vec3(center.x + Math.cos(angle) * r, center.y, center.z + Math.sin(angle) * r);
    }

    /** The chosen spot could not be reached: pick another spot near the sound (max 2 tries). */
    public boolean retryInvestigate() {
        if (investigateCenter == null || (investigateRetries >= 2 && !screamLock)) return false;
        investigateRetries++;
        investigatePos = jitterPoint(investigateCenter, Math.max(investigateJitter, 3.0));
        approachPos = null;
        investigateExpiry = ticks + (screamLock ? 20 * 180 : ZombieAIConfig.INVESTIGATE_TIMEOUT_TICKS.get());
        return true;
    }

    // ----------------------------------------------------------------- hearing (pushed in)

    /**
     * A sound reached this zombie.
     *
     * Rules:
     *  - HIGHER PRIORITY WINS, whatever the distance: gunshots > shouting > speakers/radios > normal talking
     *    (= sprinting) > walking / whispers. A zombie walking to a normal talker turns to a far-away shout.
     *  - SAME PRIORITY: the closer source wins (two people talking: it goes to the nearer one). It only
     *    switches if the other one is clearly closer, so it never flip-flops.
     *  - A one-shot sound (gunshot) at the same priority: the newest one wins.
     *  - While heading to a noise, quieter noises do not distract it.
     *  - A LOUD noise (priority 3 and up) also beats sight: it drops the player it is looking at.
     *
     * @param instant true for one-shot sounds (gunshots): no reaction delay, newest wins
     * @param kind    what made the noise (decides the priority)
     * @param dist    effective distance to the source in blocks (walls count extra): smaller = closer
     */
    public void hear(Vec3 source, double jitter, boolean instant, NoiseKind kind, double dist) {
        if (grudgeActive()) return;   // hunting the one who hit it: every sound is ignored
        boolean locked = screamLock && investigatePos != null;
        if (locked && kind != NoiseKind.SHOUT) return;   // called by a scream: only a player shout redirects it
        if (kind == NoiseKind.SHOUT) enrage();
        LivingEntity target = mob.getTarget();
        if (target != null) {
            // A player already within noticing distance is never abandoned for a far-away noise.
            double nr = ZombieAIConfig.NOTICE_RADIUS.get();
            if (target instanceof Player && mob.distanceToSqr(target) <= nr * nr) return;
            if (!kind.loud() || !ZombieAIConfig.LOUD_NOISE_BEATS_SIGHT.get() || !(target instanceof Player)) return;
            if (target.position().distanceToSqr(source) < 36.0) return;   // the noise is the target itself
            dropTarget();
        } else if (investigatePos != null && currentKind != null && kind.priority() < currentKind.priority()) {
            return;   // already heading to something more important
        }

        if (!instant) {
            if (firstHeard < 0 || ticks - lastAudible > 20) {
                firstHeard = ticks;
            }
            lastAudible = ticks;
            if (ticks - firstHeard < ZombieAIConfig.REACTION_DELAY_TICKS.get()) return;
        }

        boolean sameSource = investigateCenter != null && investigateCenter.distanceToSqr(source) < 100.0;
        boolean upgrade = locked || currentKind == null || kind.priority() > currentKind.priority();
        if (investigatePos != null && !sameSource && !upgrade && !instant) {
            // Same priority, another place: switch only if it is clearly closer, or the old one went quiet.
            boolean oldSourceQuiet = ticks - lastSourceTick > 20;
            if (!oldSourceQuiet && dist >= currentDist - 1.0) return;
        }
        lastSourceTick = ticks;
        currentDist = dist;

        boolean moved = investigateCenter == null || investigateCenter.distanceToSqr(source) > 9.0;   // > 3 blocks
        boolean due = investigatePos == null
                || upgrade
                || (instant && moved)
                || (moved && ticks - lastInvestigateUpdate >= 10)
                || ticks - lastInvestigateUpdate >= 20;
        if (due) {
            lastInvestigateUpdate = ticks;
            startInvestigateAround(source, jitter);
            currentKind = kind;
            currentDist = dist;
        }
    }

    private void dropTarget() {
        mob.setTarget(null);
        mob.getNavigation().stop();
        unseenTicks = 0;
        lastSeenPos = null;
        ownedTarget = null;
    }

    // ------------------------------------------------------------------ tick

    @Override
    public void tick() {
        if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive()) {
            return;
        }
        ticks++;
        if (ticks % 20 == 0) {
            ZombieAIEvents.refreshFollowRange(mob,
                    investigatePos != null ? mob.position().distanceTo(investigatePos) + 10.0 : 0.0);
        }
        if (investigatePos != null && ticks > investigateExpiry) {
            clearInvestigate();
        }
        if (ticks % 5 == 0) {
            updateStepHeight();
            if (rageFromScream && screamOrigin != null) {   // arrived at the screamer: the anger is gone
                double cr = ZombieAIConfig.SCREAM_CALM_RADIUS.get();
                if (mob.position().distanceToSqr(screamOrigin) <= cr * cr) {
                    calm();
                    screamOrigin = null;
                }
            }
        }
        if (ticks % 20 == 0 && mob.isPassenger()) {
            mob.stopRiding();   // zombies never sit in boats, minecarts, furniture...
        }
        if (rageUntil > 0 && ticks > rageUntil) {
            calm();
        }

        // A dormant (night/rain) zombie does not wake up for villagers/golems/turtles. A chase that
        // was already running before night fell is untouched (lastTarget was not null).
        LivingEntity current = mob.getTarget();
        if (current != null && !(current instanceof Player) && lastTarget == null
                && PerceptionUtil.isStillTime(level)) {
            mob.setTarget(null);
            current = null;
        }
        lastTarget = current;

        // Being hurt is handled the very tick it happens (just an int compare when nothing happened).
        if (mob.getLastHurtByMobTimestamp() != handledHurtStamp) {
            handleRetaliation(level, ZombieAIConfig.sight());
        }

        touchAttack(level);   // a player touching the hitbox is attacked at once
        tickGrudge(level);
        tickChaseBoost();
        if (ticks % 40 == 1) syncAggression();   // also restores the meter after a reload

        // Vision is spread over ticks: every zombie has its own phase.
        if ((ticks + mob.getId()) % SIGHT_INTERVAL != 0) {
            return;
        }

        double sight = ZombieAIConfig.sight();   // zombies are blind: 1 block
        LivingEntity target = mob.getTarget();
        if (target instanceof Player player) {
            superviseTarget(level, player, sight);
        } else if (target == null) {
            ownedTarget = null;
            // Blood smell beats sight, field of view and sleep.
            boolean found = acquireByBlood(level);
            // Frozen zombies keep their (fixed) field of view unless dormantCanSee is off.
            boolean mayLook = visionAllowed(level);
            if (!found) {
                found = noticeNearby(level);   // someone close is always found (beats any sound, awake or not)
            }
            if (!found && ZombieAIConfig.SNEAK_SCARE_ENABLED.get()) {
                sneakScare(level);             // a sneaking player it cannot see: half roar for him alone
            }
            if (!found && mayLook) {
                acquireTarget(level, sight);
            }
        }
        // Non-player targets (villagers, golems, turtles) are left to vanilla goals.
    }

    // ------------------------------------------------------------------ vision

    /** Keeps this zombie awake (able to see) for a while after it heard / smelled / felt something. */
    private void wake() {
        awakeUntil = Math.max(awakeUntil, ticks + ZombieAIConfig.AWAKE_SECONDS.get() * 20);
    }

    /**
     * "Still until sound" mode: a zombie that has not heard anything cannot see either. Once woken it can
     * use its eyes (field of view + line of sight as before) for awakeSeconds. Otherwise the old night/rain rule.
     */
    private boolean visionAllowed(ServerLevel level) {
        if (currentKind != null && currentKind.loud() && investigatePos != null) {
            return false;   // heading to a loud noise: what it sees does not matter
        }
        if (ZombieAIConfig.STILL_UNTIL_SOUND.get()) {
            return ticks < awakeUntil;
        }
        return !PerceptionUtil.isDormantTime(level) || ZombieAIConfig.DORMANT_CAN_SEE.get();
    }

    private boolean acquireTarget(ServerLevel level, double sight) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) || !p.isAlive()) continue;
            double d = mob.distanceToSqr(p);
            if (d > sight * sight || d >= bestDist) continue;
            if (!mob.canAttack(p)) continue;
            if (PerceptionUtil.canSee(mob, p, sight, true)) {   // must be in front of the zombie
                best = p;
                bestDist = d;
            }
        }
        if (best == null) return false;
        setVisualTarget(best);
        return true;
    }

    /**
     * A zombie that is awake or walking to a sound targets the nearest player within noticeRadius (default 4)
     * that it has a clear line to, no matter who made the sound. Also fixes zombies that stopped next to a
     * player without hitting them (investigation ended before the 1-block eyes could see the player).
     */
    private boolean noticeNearby(ServerLevel level) {
        double radius = ZombieAIConfig.NOTICE_RADIUS.get();
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) || !p.isAlive()) continue;
            double d = mob.distanceToSqr(p);
            if (d > radius * radius || d >= bestDist || !mob.canAttack(p)) continue;
            if (PerceptionUtil.canSee(mob, p, radius, false)) {
                best = p;
                bestDist = d;
            }
        }
        if (best == null) return false;
        setVisualTarget(best);
        return true;
    }

    /** Smelling blood: target a bleeding player in smell range, no line of sight or facing needed. */
    private boolean acquireByBlood(ServerLevel level) {
        if (!ZombieAIConfig.BLOOD_SMELL_ENABLED.get()) return false;
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) || !p.isAlive()) continue;
            double smell = BloodSense.smellRange(p, level.getServer());
            if (smell <= 0.0) continue;
            double d = mob.distanceTo(p);
            if (d > smell || d >= bestDist || !mob.canAttack(p)) continue;
            best = p;
            bestDist = d;
        }
        if (best == null) return false;
        setVisualTarget(best);
        return true;
    }

    private void setVisualTarget(Player p) {
        endSearch();
        wake();
        ownedTarget = p;
        mob.setTarget(p);
        lastSeenPos = p.position();
        unseenTicks = 0;
        firstHeard = -1;
        clearInvestigate();
    }

    private void superviseTarget(ServerLevel level, Player player, double sight) {
        if (!EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(player) || !player.isAlive()
                || player.level() != mob.level()) {
            mob.setTarget(null);
            mob.getNavigation().stop();
            unseenTicks = 0;
            lastSeenPos = null;
            return;
        }
        // Blood: while it smells the player it keeps following, even without seeing them.
        double smell = BloodSense.smellRange(player, level.getServer());
        if (smell > 0.0 && mob.distanceTo(player) <= smell) {
            ownedTarget = player;
            unseenTicks = 0;
            lastSeenPos = player.position();
            return;
        }
        // A target set by ANOTHER mod (e.g. Zombie Awareness' own sight hunting) must pass our vision rules.
        if (player != ownedTarget) {
            if (ZombieAIConfig.VALIDATE_FOREIGN_TARGETS.get()
                    && (!visionAllowed(level) || !PerceptionUtil.canSee(mob, player, sight, true))) {
                mob.setTarget(null);
                mob.getNavigation().stop();
                return;
            }
            ownedTarget = player;
        }
        // Already tracking: it keeps the player for as long as the player is inside noticeRadius with a clear line.
        // (With only the 1-block sight range the target was dropped 0.5s after being picked, so zombies walked
        // up to the player and then never attacked.)
        double track = Math.max(sight, ZombieAIConfig.NOTICE_RADIUS.get());
        if (PerceptionUtil.canSee(mob, player, track, false)) {   // it turns to follow
            unseenTicks = 0;
            lastSeenPos = player.position();
            return;
        }
        if (lastSeenPos == null) {
            lastSeenPos = player.position();
        }
        unseenTicks += SIGHT_INTERVAL;
        if (unseenTicks > ZombieAIConfig.LOSE_SIGHT_GRACE_TICKS.get()) {
            mob.setTarget(null);
            mob.getNavigation().stop();
            if (ZombieAIConfig.INVESTIGATE_LAST_SEEN.get()) {
                startInvestigate(lastSeenPos);
            }
            lastSeenPos = null;
            unseenTicks = 0;
            ownedTarget = null;
        }
    }

    /** Replaces vanilla HurtByTargetGoal, which kept tracking attackers through walls. */
    private void handleRetaliation(ServerLevel level, double sight) {
        int stamp = mob.getLastHurtByMobTimestamp();
        if (stamp == handledHurtStamp) return;
        handledHurtStamp = stamp;
        if (mob.getTarget() != null) return;
        if (mob.getLastHurtByMob() instanceof Player p
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(p) && p.isAlive()) {
            if (PerceptionUtil.canSee(mob, p, sight, false)) {
                setVisualTarget(p);
            } else {
                // Hit by someone we cannot see: go to where they hit us from, and call the pack.
                startInvestigate(p.position());
                Vec3 rally = ZombieAIConfig.RALLY_AT_ATTACKER.get() ? p.position() : mob.position();
                alertNearby(level, rally);
            }
        }
    }

    // ------------------------------------------------------------------- alert

    private void alertNearby(ServerLevel level, Vec3 rally) {
        alertNearby(level, rally, ZombieAIConfig.ALERT_RADIUS.get());
    }

    private void alertNearby(ServerLevel level, Vec3 rally, double radius) {
        if (radius <= 0.0) return;
        double jitter = ZombieAIConfig.INVESTIGATE_RADIUS.get();
        AABB box = mob.getBoundingBox().inflate(radius);
        List<Zombie> others = level.getEntitiesOfClass(Zombie.class, box,
                m -> m != mob && m.isAlive() && ZombieScale.applies(m));
        for (Zombie other : others) {
            if (other.distanceToSqr(mob) > radius * radius) continue;
            PerceptionGoal g = of(other);
            if (g != null) {
                g.receiveAlert(rally, jitter);
            }
        }
    }

    /** Called by a neighbour: gather near the given point (approximate), unless already fighting. */
    public void receiveAlert(Vec3 center, double jitter) {
        if (grudgeActive()) return;
        if (mob.getTarget() != null) return;
        if (screamLock && investigatePos != null) return;
        if (investigatePos != null && currentKind != null) return;   // already heading to a noise
        startInvestigateAround(center, jitter);
        firstHeard = -1;
    }
}
