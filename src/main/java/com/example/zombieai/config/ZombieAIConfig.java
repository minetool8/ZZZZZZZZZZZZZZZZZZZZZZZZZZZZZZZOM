package com.example.zombieai.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;

public final class ZombieAIConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue SIGHT_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue FIELD_OF_VIEW;
    public static final ForgeConfigSpec.DoubleValue SNEAK_SIGHT_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue LOSE_SIGHT_GRACE_TICKS;
    public static final ForgeConfigSpec.BooleanValue INVESTIGATE_LAST_SEEN;
    public static final ForgeConfigSpec.BooleanValue USE_VISIBILITY_MODIFIERS;

    public static final ForgeConfigSpec.DoubleValue HEARING_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue WALL_ATTENUATION;
    public static final ForgeConfigSpec.DoubleValue RAIN_HEARING_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue LOUDNESS_ENABLED;
    public static final ForgeConfigSpec.DoubleValue WHISPER_RANGE;
    public static final ForgeConfigSpec.DoubleValue SHOUT_RANGE;
    public static final ForgeConfigSpec.DoubleValue WHISPER_BIAS_DB;
    public static final ForgeConfigSpec.DoubleValue SHOUT_BIAS_DB;
    public static final ForgeConfigSpec.BooleanValue REDIRECT_TO_NEWEST_SOUND;
    public static final ForgeConfigSpec.BooleanValue LOUD_NOISE_BEATS_SIGHT;
    public static final ForgeConfigSpec.BooleanValue SHOUT_GROWL_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SHOUT_GROWL_ZOMBIES_COME;
    public static final ForgeConfigSpec.IntValue SHOUT_GROWL_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue SHOUT_GROWL_MAX_ZOMBIES;
    public static final ForgeConfigSpec.DoubleValue SHOUT_GROWL_VOLUME;
    public static final ForgeConfigSpec.DoubleValue WALK_NOISE_RADIUS;

    // Simple Voice Radio / Speaker support
    public static final ForgeConfigSpec.BooleanValue RADIO_ENABLED;
    public static final ForgeConfigSpec.DoubleValue RADIO_RANGE;
    public static final ForgeConfigSpec.DoubleValue SPRINT_NOISE_RADIUS;
    public static final ForgeConfigSpec.DoubleValue SNEAK_NOISE_RADIUS;
    public static final ForgeConfigSpec.BooleanValue CREATIVE_MAKES_NOISE;
    public static final ForgeConfigSpec.IntValue REACTION_DELAY_TICKS;
    public static final ForgeConfigSpec.DoubleValue INVESTIGATE_RADIUS;
    public static final ForgeConfigSpec.IntValue INVESTIGATE_TIMEOUT_TICKS;

    public static final ForgeConfigSpec.BooleanValue DORMANT_AT_NIGHT;
    public static final ForgeConfigSpec.BooleanValue DORMANT_IN_RAIN;
    public static final ForgeConfigSpec.BooleanValue DORMANT_CAN_SEE;
    public static final ForgeConfigSpec.BooleanValue STILL_UNTIL_SOUND;
    public static final ForgeConfigSpec.IntValue AWAKE_SECONDS;

    public static final ForgeConfigSpec.DoubleValue ALERT_RADIUS;
    public static final ForgeConfigSpec.BooleanValue RALLY_AT_ATTACKER;

    public static final ForgeConfigSpec.BooleanValue BLOOD_SMELL_ENABLED;
    public static final ForgeConfigSpec.DoubleValue BLOOD_SMELL_RANGE;
    public static final ForgeConfigSpec.BooleanValue VALIDATE_FOREIGN_TARGETS;
    public static final ForgeConfigSpec.BooleanValue STRIP_ZA_SPEED_BOOST;

    public static final ForgeConfigSpec.BooleanValue WALL_HOP_ENABLED;
    public static final ForgeConfigSpec.IntValue WALL_HOP_MAX_HEIGHT;
    public static final ForgeConfigSpec.BooleanValue SMART_APPROACH;

    public static final ForgeConfigSpec.DoubleValue NOTICE_RADIUS;
    public static final ForgeConfigSpec.BooleanValue HIT_REACT_ENABLED;
    public static final ForgeConfigSpec.DoubleValue HIT_REACT_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue HEAD_STAGGER_ENABLED;
    public static final ForgeConfigSpec.DoubleValue HEAD_FALL_CHANCE;
    public static final ForgeConfigSpec.DoubleValue HEAD_KNOCKBACK_BLOCKS;
    public static final ForgeConfigSpec.BooleanValue CRAWL_RECOVER_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PROCEDURAL_GETUP;
    public static final ForgeConfigSpec.BooleanValue HEAD_HEALTH_ENABLED;
    public static final ForgeConfigSpec.BooleanValue HIT_DEBUG;
    public static final ForgeConfigSpec.DoubleValue BODY_HEAL_MAX_FRACTION;
    public static final ForgeConfigSpec.DoubleValue UNDREAD_CHANCE;
    public static final ForgeConfigSpec.IntValue UNDREAD_REVIVE_SECONDS;
    public static final ForgeConfigSpec.IntValue UNDREAD_RISE_SECONDS;
    public static final ForgeConfigSpec.DoubleValue UNDREAD_CORPSE_HEAL_VOXELS_PER_SECOND;
    public static final ForgeConfigSpec.IntValue UNDREAD_MAX_DOWN_SECONDS;
    public static final ForgeConfigSpec.IntValue UNDREAD_HEAL_MIN_SECONDS;
    public static final ForgeConfigSpec.IntValue UNDREAD_HEAL_MAX_SECONDS;
    public static final ForgeConfigSpec.IntValue UNDREAD_GET_UP_SECONDS;
    public static final ForgeConfigSpec.BooleanValue FAKE_DEATH_ENABLED;
    public static final ForgeConfigSpec.DoubleValue FAKE_DEATH_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue FAKE_DEATH_CHANCE;
    public static final ForgeConfigSpec.IntValue FAKE_DEATH_MIN_SECONDS;
    public static final ForgeConfigSpec.IntValue FAKE_DEATH_MAX_SECONDS;
    public static final ForgeConfigSpec.BooleanValue RISE_MULTIPASS;
    public static final ForgeConfigSpec.BooleanValue BODY_HEAL_ENABLED;
    public static final ForgeConfigSpec.IntValue BODY_HEAL_DELAY_SECONDS;
    public static final ForgeConfigSpec.DoubleValue BODY_HEAL_VOXELS_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue HEAD_START_FRACTION;
    public static final ForgeConfigSpec.DoubleValue HEAD_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue NON_LOCATIONAL_HITS_HEAD;
    public static final ForgeConfigSpec.DoubleValue SWIMMER_CHANCE;
    public static final ForgeConfigSpec.DoubleValue WADE_SPEED_FACTOR;
    public static final ForgeConfigSpec.DoubleValue SWIM_SPEED_FACTOR;
    public static final ForgeConfigSpec.BooleanValue FLOOR_ROUTING;
    public static final ForgeConfigSpec.IntValue FLOOR_ROUTE_MAX_NODES;
    public static final ForgeConfigSpec.BooleanValue WALL_SQUEEZE_ENABLED;
    public static final ForgeConfigSpec.DoubleValue WALL_SQUEEZE_MAX_TURN;
    public static final ForgeConfigSpec.DoubleValue WALL_SQUEEZE_RANGE;
    public static final ForgeConfigSpec.BooleanValue BOTTLES_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> BOTTLE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue BOTTLE_NOISE_RADIUS;
    public static final ForgeConfigSpec.IntValue BOTTLE_COOLDOWN_SECONDS;
    public static final ForgeConfigSpec.IntValue BOTTLE_MAX_STACK;
    public static final ForgeConfigSpec.DoubleValue BOTTLE_THROW_SPEED;
    public static final ForgeConfigSpec.DoubleValue BOTTLE_GRAVITY;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> DOOR_BASH_SOUNDS;
    public static final ForgeConfigSpec.DoubleValue DOOR_BASH_NOISE_RADIUS;
    public static final ForgeConfigSpec.BooleanValue STACKING_ENABLED;
    public static final ForgeConfigSpec.DoubleValue STACKING_REACH;
    public static final ForgeConfigSpec.BooleanValue AGGRESSION_ENABLED;
    public static final ForgeConfigSpec.DoubleValue AGGRESSION_MAX;
    public static final ForgeConfigSpec.DoubleValue AGGRESSION_FULL_FRACTION;
    public static final ForgeConfigSpec.BooleanValue SEARCH_ENABLED;
    public static final ForgeConfigSpec.IntValue SEARCH_RADIUS;
    public static final ForgeConfigSpec.IntValue SEARCH_SECONDS;
    public static final ForgeConfigSpec.DoubleValue SEARCH_SPEED;
    public static final ForgeConfigSpec.BooleanValue CHASE_BOOST_ENABLED;
    public static final ForgeConfigSpec.DoubleValue CHASE_BOOST_STEP;
    public static final ForgeConfigSpec.DoubleValue CHASE_BOOST_MAX;
    public static final ForgeConfigSpec.DoubleValue CHASE_BOOST_STEP_SECONDS;
    public static final ForgeConfigSpec.BooleanValue SNEAK_SCARE_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SNEAK_SCARE_RADIUS;
    public static final ForgeConfigSpec.IntValue SNEAK_SCARE_COOLDOWN_SECONDS;
    public static final ForgeConfigSpec.IntValue SNEAK_SCARE_CUT_TICKS;
    public static final ForgeConfigSpec.DoubleValue HIT_SCREAM_CHANCE;
    public static final ForgeConfigSpec.DoubleValue LOST_SCREAM_CHANCE;
    public static final ForgeConfigSpec.IntValue SCREAM_RADIUS;
    public static final ForgeConfigSpec.DoubleValue SCREAM_VOLUME;
    public static final ForgeConfigSpec.IntValue SCREAM_TICKS_OVERRIDE;
    public static final ForgeConfigSpec.BooleanValue SCREAM_PLAY_ALL;
    public static final ForgeConfigSpec.BooleanValue SCREAM_KEEP_LEGS;
    public static final ForgeConfigSpec.IntValue SCREAM_LAYERS;
    public static final ForgeConfigSpec.DoubleValue SCREAM_TILT_DEGREES;
    public static final ForgeConfigSpec.DoubleValue SCREAM_CALM_RADIUS;
    public static final ForgeConfigSpec.IntValue SCREAM_RAGE_SECONDS;
    public static final ForgeConfigSpec.IntValue GRUDGE_SECONDS;
    public static final ForgeConfigSpec.IntValue GRUDGE_TRACK_RANGE;
    public static final ForgeConfigSpec.BooleanValue RAGE_ENABLED;
    public static final ForgeConfigSpec.IntValue RAGE_SECONDS;
    public static final ForgeConfigSpec.DoubleValue RAGE_SPEED_BONUS;
    public static final ForgeConfigSpec.DoubleValue RAGE_BREAK_BONUS;
    public static final ForgeConfigSpec.BooleanValue RAGE_BREAK_ENABLED;
    public static final ForgeConfigSpec.BooleanValue BREAK_WHEN_NO_PATH;
    public static final ForgeConfigSpec.DoubleValue BREAK_TICKS_PER_HARDNESS;
    public static final ForgeConfigSpec.DoubleValue BREAK_MAX_HARDNESS;

    public static final ForgeConfigSpec.DoubleValue MIN_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue MAX_DISTANCE;
    public static final ForgeConfigSpec.IntValue COMMAND_PERMISSION_LEVEL;

    private static volatile ModConfig modConfig;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Visual detection").push("vision");
        SIGHT_DISTANCE = b.comment("Zombies are BLIND: they only see a player who is within 1 block AND in clear line of sight.",
                        "This can never be more than 1.0 (hard limit). Everything else is hearing.")
                .defineInRange("sightDistance", 1.0, 0.1, 1.0);
        FIELD_OF_VIEW = b.comment("Total field of view in degrees. 360 = the 1-block sight works all around the zombie (default).",
                        "Lower it if zombies should not see a player right behind them.")
                .defineInRange("fieldOfViewDegrees", 360.0, 10.0, 360.0);
        SNEAK_SIGHT_MULTIPLIER = b.comment("Sight range multiplier while the target sneaks (0.1 = only 10% of normal range). 1.0 = sneaking has no effect.")
                .defineInRange("sneakSightMultiplier", 0.1, 0.0, 1.0);
        LOSE_SIGHT_GRACE_TICKS = b.comment("Ticks a target may be hidden before the zombie drops it (prevents flicker at corners).",
                        "During this short window vanilla attack movement still uses the real position.")
                .defineInRange("loseSightGraceTicks", 10, 0, 200);
        INVESTIGATE_LAST_SEEN = b.comment("After losing sight, walk to the last position the player was SEEN (not the live position).")
                .define("investigateLastSeen", true);
        USE_VISIBILITY_MODIFIERS = b.comment("Scale sight distance by vanilla visibility (sneaking, invisibility, mob heads).")
                .define("useVisibilityModifiers", true);
        b.pop();

        b.comment("Microphone hearing (Simple Voice Chat)").push("hearing");
        HEARING_DISTANCE = b.comment("Max distance (blocks) at which a talking player can be heard.")
                .defineInRange("hearingDistance", 32.0, 1.0, 1024.0);
        WALL_ATTENUATION = b.comment("Extra 'effective distance' (blocks) added per solid block between zombie and speaker.")
                .defineInRange("wallAttenuationPerBlock", 4.0, 0.0, 128.0);
        RAIN_HEARING_MULTIPLIER = b.comment("Hearing range multiplier while it is raining (0.2 = range reduced by 80%).")
                .defineInRange("rainHearingMultiplier", 0.2, 0.0, 1.0);
        WALK_NOISE_RADIUS = b.comment("Zombies hear a WALKING player (and jumps) within this many blocks. 0 disables.")
                .defineInRange("walkNoiseRadius", 8.0, 0.0, 64.0);
        SPRINT_NOISE_RADIUS = b.comment("Zombies hear a SPRINTING player within this many blocks.")
                .defineInRange("sprintNoiseRadius", 20.0, 0.0, 128.0);
        SNEAK_NOISE_RADIUS = b.comment("Zombies hear a SNEAKING player within this many blocks. 0 = sneaking is silent.")
                .defineInRange("sneakNoiseRadius", 0.0, 0.0, 32.0);
        CREATIVE_MAKES_NOISE = b.comment("Creative-mode players are heard too (voice chat, footsteps), so you can test everything.",
                        "Zombies still never ATTACK creative players. Turn off for normal play.")
                .define("creativeMakesNoise", true);
        REACTION_DELAY_TICKS = b.comment("Ticks a player must be continuously audible before the zombie reacts (20 = 1s).")
                .defineInRange("reactionDelayTicks", 0, 0, 200);
        INVESTIGATE_RADIUS = b.comment("Random error (blocks) applied to the sound location: zombies only know the APPROXIMATE spot.")
                .defineInRange("investigateRadius", 4.0, 0.0, 32.0);
        INVESTIGATE_TIMEOUT_TICKS = b.comment("Give up investigating after this many ticks.")
                .defineInRange("investigateTimeoutTicks", 300, 20, 6000);
        LOUDNESS_ENABLED = b.comment("Voice loudness decides how far zombies hear you: whisper / talking / shouting.",
                        "false = every voice counts as normal talking.")
                .define("loudnessEnabled", true);
        WHISPER_RANGE = b.comment("Hearing range (blocks) for a whisper (voice quieter than whisperMaxDb).")
                .defineInRange("whisperRange", 1.0, 0.0, 32.0);
        SHOUT_RANGE = b.comment("Hearing range (blocks) for shouting (voice louder than shoutMinDb).")
                .defineInRange("shoutRange", 100.0, 1.0, 1024.0);
        WHISPER_BIAS_DB = b.comment("Fine-tune after /voice calibrate. Positive = more of your quiet talking counts as a whisper.",
                        "Units are mic level steps (about 1 dB each). 0 = exactly the middle between your whisper and your normal voice.")
                .defineInRange("whisperBias", 0.0, -20.0, 20.0);
        SHOUT_BIAS_DB = b.comment("Fine-tune after /voice calibrate. Positive = you have to be louder before it counts as shouting.")
                .defineInRange("shoutBias", 0.0, -20.0, 20.0);
        REDIRECT_TO_NEWEST_SOUND = b.comment("Zombie Awareness sounds (gunshots, mining, doors...): zombies that can hear a NEW sound at once turn and walk to it,",
                        "even if they were already walking to an older one.")
                .define("redirectToNewestSound", true);
        LOUD_NOISE_BEATS_SIGHT = b.comment("A LOUD noise (normal talking, shouting, sprinting, gunshots and other Zombie Awareness sounds) somewhere else beats what the zombie sees:",
                        "it drops the player in front of it and goes to the noise instead, and ignores quiet noises and its eyes until it gets there.",
                        "Whispers, walking and jumping are not loud enough.",
                        "NOISE PRIORITY (a zombie always goes to the higher one, even if a lower one is closer; same priority = the closer one wins):",
                        "  gunshots / Zombie Awareness sounds  >  shouting  >  speakers & radios  >  normal talking (= sprinting)  >  walking / whispers")
                .define("loudNoiseBeatsSight", true);
        SHOUT_GROWL_ENABLED = b.comment("When you shout and zombies BEYOND normal talking range hear it, everyone in the shout radius hears loud growls from their direction.")
                .define("shoutGrowlEnabled", true);
        SHOUT_GROWL_ZOMBIES_COME = b.comment("Zombies BEYOND normal talking range that hear your shout (and growl) walk to the spot you shouted from, right away.",
                        "Still respects loudNoiseBeatsSight for zombies that are already chasing a player.")
                .define("shoutGrowlZombiesCome", true);
        SHOUT_GROWL_COOLDOWN_TICKS = b.comment("Minimum ticks between growls per shouting player (20 = 1 second).")
                .defineInRange("shoutGrowlCooldownTicks", 100, 20, 2400);
        SHOUT_GROWL_MAX_ZOMBIES = b.comment("How many far zombies growl per shout.")
                .defineInRange("shoutGrowlMaxZombies", 3, 1, 10);
        SHOUT_GROWL_VOLUME = b.comment("Volume of the growl (above 1 = carries further).")
                .defineInRange("shoutGrowlVolume", 5.0, 1.0, 16.0);

        // Simple Voice Radio / Speaker support
        RADIO_ENABLED = b.comment("Speakers, radios and other audio that plays through Simple Voice Chat (made by other mods, not by a player talking)",
                        "attract zombies. They rank above normal talking, but below shouting and gunshots.")
                .define("radioEnabled", true);
        RADIO_RANGE = b.comment("Hearing range (blocks) for a speaker / radio (walls and rain reduce it like for voices).")
                .defineInRange("radioRange", 64.0, 1.0, 1024.0);
        b.pop();

        b.comment("Dormancy: idle zombies stand perfectly still (no walking, no head turning) but still hear.",
                        "Zombies that are chasing or investigating are never stopped.").push("dormancy");
        DORMANT_AT_NIGHT = b.comment("Idle zombies freeze at night (normal day/night dimensions only).")
                .define("dormantAtNight", true);
        DORMANT_IN_RAIN = b.comment("Idle zombies freeze while it rains.")
                .define("dormantInRain", true);
        DORMANT_CAN_SEE = b.comment("A frozen zombie can still notice players inside its (fixed) field of view.")
                .define("dormantCanSee", true);
        STILL_UNTIL_SOUND = b.comment("Idle zombies stand COMPLETELY still, day and night: no wandering, no head turning, no walking at all,",
                        "until they hear something (voice, footsteps, gunshots, mining...), smell blood, or get hurt.",
                        "While this is on, dormantAtNight / dormantInRain / dormantCanSee are not used.")
                .define("stillUntilSound", true);
        AWAKE_SECONDS = b.comment("After a zombie hears something it is awake this long: it can see (inside its field of view) and so can find you.",
                        "When the time is up and it has nothing to do, it freezes again.")
                .defineInRange("awakeSeconds", 20, 1, 300);
        b.pop();

        b.comment("Pack alert: a zombie hurt by a player it cannot see calls its neighbours").push("alert");
        ALERT_RADIUS = b.comment("Radius (blocks) in which other zombies/husks are alerted. 0 disables the alert.")
                .defineInRange("alertRadius", 32.0, 0.0, 128.0);
        RALLY_AT_ATTACKER = b.comment("true = neighbours gather near where the ATTACKER was (approximate, uses investigateRadius).",
                        "false = neighbours gather where the hurt zombie is standing.")
                .define("rallyAtAttacker", true);
        b.pop();

        b.comment("Blood smell (uses the Zombie Awareness mod's blood scents)").push("blood");
        BLOOD_SMELL_ENABLED = b.comment("A bleeding player is smelled and followed even when unseen, through walls, from behind, at night or in rain.")
                .define("bloodSmellEnabled", true);
        BLOOD_SMELL_RANGE = b.comment("Smell range scale in blocks. A fresh Zombie Awareness blood scent (strength 60) reaches about 60% of this, fading over 30 seconds.")
                .defineInRange("bloodSmellRange", 64.0, 1.0, 256.0);
        b.pop();

        b.comment("Compatibility with Zombie Awareness").push("compat");
        VALIDATE_FOREIGN_TARGETS = b.comment("A player targeted by ANOTHER mod must still pass our line-of-sight / field-of-view rules (blood excepted).")
                .define("validateForeignTargets", true);
        STRIP_ZA_SPEED_BOOST = b.comment("Remove Zombie Awareness' random speed bonus from zombies/husks so it does not stack on our speed distribution.")
                .define("stripZombieAwarenessSpeedBoost", true);
        b.pop();

        b.comment("Getting past walls and reaching high-up players").push("movement");
        WALL_HOP_ENABLED = b.comment("A zombie that is stuck at a wall (it wants to go somewhere but is not moving) leaps up onto the ledge in front of it.")
                .define("wallHopEnabled", true);
        WALL_HOP_MAX_HEIGHT = b.comment("Highest wall/ledge (in blocks) a zombie can leap onto. 3 = up to a 3-block wall.")
                .defineInRange("wallHopMaxHeight", 3, 1, 4);
        SMART_APPROACH = b.comment("When a sound is 3+ blocks above the zombie and there is no walkable path up to it (player on a roof edge, cliff, tower),",
                        "the zombie walks to the ground right BENEATH the sound instead of hunting for the way to the same edge.",
                        "If there IS a real path (stairs, ramps) it still takes it.")
                .define("smartApproach", true);
        b.pop();

        b.comment("Close-range noticing and shout rage").push("combat");
        NOTICE_RADIUS = b.comment("A zombie that is awake / walking to a sound targets any player this close (blocks) with a clear line, instead of the sound.")
                .defineInRange("noticeRadius", 4.0, 1.0, 16.0);
        HIT_REACT_ENABLED = b.comment("Hits react where they land: head / shoulder / torso hits knock the upper body around (client animation).")
                .define("hitReactEnabled", true);
        HIT_REACT_STRENGTH = b.comment("How far the upper body is knocked by a hit (1 = normal).")
                .defineInRange("hitReactStrength", 1.0, 0.0, 3.0);
        HEAD_STAGGER_ENABLED = b.comment("A head hit that does not kill a standing zombie makes it stagger (head snaps back, arms flail) before it carries on.")
                .define("headStaggerEnabled", true);
        HEAD_FALL_CHANCE = b.comment("Chance (0-1) that a survived headshot knocks the zombie off its feet: it falls on its back and gets up again.")
                .defineInRange("headFallChance", 0.2, 0.0, 1.0);
        HEAD_KNOCKBACK_BLOCKS = b.comment("How far a survived headshot pushes the zombie back (blocks, about).")
                .defineInRange("headKnockbackBlocks", 0.5, 0.0, 3.0);
        PROCEDURAL_GETUP = b.comment("A zombie that gets up from lying (Undread, a crawler whose legs healed) works out how to do it from the way its body really lies",
                "(back, stomach, side) with planted hands and feet and its own strength, instead of playing a prepared animation.",
                "Off = the prepared get-ups. Get-ups with broken legs and the headshot falls always use the prepared ones.")
                .define("proceduralGetUp", true);
        CRAWL_RECOVER_ENABLED = b.comment("A zombie that crawls because of an injured leg (PixelGore) keeps crawling while its legs heal (after the body heal delay), and gets up the moment they can carry it again, with the get-up animation and walks again.")
                .define("crawlRecoverEnabled", true);
        BOTTLES_ENABLED = b.comment("Glass bottle blocks (ConquestReforged) can be broken and picked up even in adventure mode, and bottle items are thrown like snowballs.")
                .define("bottlesEnabled", true);
        BOTTLE_BLOCKS = b.comment("Registry ids of the bottle blocks / items that work this way.")
                .defineList("bottleBlocks", java.util.List.of("conquest:bottle", "conquest:broken_bottle", "conquest:brown_bottle",
                        "conquest:small_bottle", "conquest:soda_bottle", "conquest:bottle_of_wine", "conquest:bottle_of_frankincense",
                        "conquest:blue_bottle", "conquest:white_bottle"), o -> o instanceof String);
        BOTTLE_NOISE_RADIUS = b.comment("A bottle breaking (thrown or smashed) attracts every zombie within this many blocks.")
                .defineInRange("bottleNoiseRadius", 10.0, 1.0, 128.0);
        BOTTLE_COOLDOWN_SECONDS = b.comment("Seconds before the next bottle can be thrown (all bottle kinds share it).")
                .defineInRange("bottleThrowCooldownSeconds", 10, 0, 600);
        BOTTLE_MAX_STACK = b.comment("Bottles stack up to this many per slot (anything above is split into other slots / dropped).")
                .defineInRange("bottleMaxStack", 3, 1, 64);
        BOTTLE_THROW_SPEED = b.comment("Launch speed of a thrown bottle (1.5 = a thrown snowball).")
                .defineInRange("bottleThrowSpeed", 1.5, 0.1, 5.0);
        BOTTLE_GRAVITY = b.comment("Gravity of a thrown bottle per tick (0.03 = a thrown snowball). Higher = a steeper curve.")
                .defineInRange("bottleGravity", 0.03, 0.0, 0.5);
        DOOR_BASH_SOUNDS = b.comment("Sound ids that count as a door being bashed (KickShatter / SpookyDoors kick). A zombie-door sound near a player",
                        "attracts zombies. Add the exact id your door-bash sound uses if it is not in this list.")
                .defineList("doorBashSounds", java.util.List.of("minecraft:entity.zombie.attack_wooden_door",
                        "minecraft:entity.zombie.attack_iron_door", "minecraft:entity.zombie.break_wooden_door"), o -> o instanceof String);
        DOOR_BASH_NOISE_RADIUS = b.comment("Zombies within this many blocks of a door bash come to it.")
                .defineInRange("doorBashNoiseRadius", 40.0, 1.0, 256.0);
        STACKING_ENABLED = b.comment("Zombies climb on top of each other to reach a player they cannot reach alone.")
                .define("stackingEnabled", true);
        STACKING_REACH = b.comment("A zombie climbs onto another one whose head is at most this many blocks above its feet.")
                .defineInRange("stackingReach", 2.4, 1.0, 4.0);
        AGGRESSION_ENABLED = b.comment("Aggression meter: the more damage a zombie has taken, the faster it gets.")
                .define("aggressionEnabled", true);
        AGGRESSION_MAX = b.comment("The most extra speed the aggression meter can give (0.20 = +20% of its normal speed).")
                .defineInRange("aggressionMax", 0.20, 0.0, 2.0);
        AGGRESSION_FULL_FRACTION = b.comment("The meter is full once the zombie has taken this fraction of its max health in damage.")
                .defineInRange("aggressionFullFraction", 0.5, 0.05, 5.0);
        SEARCH_ENABLED = b.comment("A zombie that walked to a sound and still sees nobody searches the area around that sound.")
                .define("searchEnabled", true);
        SEARCH_RADIUS = b.comment("Blocks around the place the sound came from that the zombie wanders through while searching.")
                .defineInRange("searchRadius", 20, 2, 128);
        SEARCH_SECONDS = b.comment("How long it searches before it stops and stands still.")
                .defineInRange("searchSeconds", 30, 1, 600);
        SEARCH_SPEED = b.comment("Walking speed while searching, as a fraction of its normal speed (0.3 = 30%).")
                .defineInRange("searchSpeed", 0.3, 0.05, 1.0);
        CHASE_BOOST_ENABLED = b.comment("A zombie running after a player gets faster and faster; it resets when it loses the player.")
                .define("chaseBoostEnabled", true);
        CHASE_BOOST_STEP = b.comment("Speed gained per step (0.05 = +5%).")
                .defineInRange("chaseBoostStep", 0.05, 0.0, 1.0);
        CHASE_BOOST_MAX = b.comment("Highest chase speed bonus (0.25 = +25%).")
                .defineInRange("chaseBoostMax", 0.25, 0.0, 5.0);
        CHASE_BOOST_STEP_SECONDS = b.comment("Seconds of chasing between two steps.")
                .defineInRange("chaseBoostStepSeconds", 2.0, 0.1, 60.0);
        SNEAK_SCARE_ENABLED = b.comment("A zombie that cannot see a sneaking player next to it lets out a half roar that everyone nearby hears.")
                .define("sneakScareEnabled", true);
        SNEAK_SCARE_RADIUS = b.comment("Blocks: how close a sneaking player must be to the zombie for the scare (zombies already HEAR sneaking from 4).")
                .defineInRange("sneakScareRadius", 7.0, 1.0, 32.0);
        SNEAK_SCARE_COOLDOWN_SECONDS = b.comment("Minimum seconds between two scares for the same player.")
                .defineInRange("sneakScareCooldownSeconds", 10, 1, 600);
        SNEAK_SCARE_CUT_TICKS = b.comment("The growl is cut off after about this many ticks (a little random), just a short scare.")
                .defineInRange("sneakScareCutTicks", 6, 1, 60);
        HIT_SCREAM_CHANCE = b.comment("Chance that a zombie screams the FIRST time it is ever hit by a player (any damage: melee, arrow, gun...).",
                        "A scream calls every zombie within screamRadius.")
                .defineInRange("hitScreamChance", 0.30, 0.0, 1.0);
        LOST_SCREAM_CHANCE = b.comment("Chance that a zombie screams when it could not find the player that hit it for grudgeSeconds.")
                .defineInRange("lostScreamChance", 0.5, 0.0, 1.0);
        SCREAM_RADIUS = b.comment("Blocks around a screaming zombie in which other zombies are called.")
                .defineInRange("screamRadius", 250, 1, 512);
        SCREAM_VOLUME = b.comment("Loudness of the scream. Audible range is about 16 x this many blocks (16 = 256 blocks).")
                .defineInRange("screamVolume", 16.0, 1.0, 32.0);
        SCREAM_TICKS_OVERRIDE = b.comment("Length of the screaming itself in ticks (20 = 1 s). 0 = automatic: the length of the scream sound that plays.",
                        "Before it the zombie holds its pose for 2 s, after it for 2 s.")
                .defineInRange("screamTicksOverride", 0, 0, 600);
        SCREAM_PLAY_ALL = b.comment("false: each scream plays ONE of the three scream sounds (random). true: all three play at the same time.")
                .define("screamPlayAllThree", false);
        SCREAM_KEEP_LEGS = b.comment("While a zombie leans back to scream its legs stay where they are (client side).")
                .define("screamKeepLegsStill", true);
        SCREAM_LAYERS = b.comment("How many copies of the scream sound are played at the same moment. One sound is capped at 100% volume",
                        "by Minecraft; stacked copies add up, so more layers = louder.")
                .defineInRange("screamLayers", 6, 1, 12);
        SCREAM_TILT_DEGREES = b.comment("How far the screaming zombie leans its back backwards (visible to clients with the mod).",
                        "Negative values lean forward instead.")
                .defineInRange("screamTiltDegrees", 25.0, -90.0, 90.0);
        SCREAM_CALM_RADIUS = b.comment("A zombie that was angered by a scream calms down (loses the speed / breaking boost) once it is this close to the screamer.")
                .defineInRange("screamCalmRadius", 5.0, 1.0, 32.0);
        SCREAM_RAGE_SECONDS = b.comment("Zombies that hear a scream are enraged (+speed, faster block breaking) for at least this long.")
                .defineInRange("screamRageSeconds", 120, 1, 1200);
        GRUDGE_SECONDS = b.comment("A player that hits a zombie is hunted for this long, ignoring every sound. Seeing / reaching him renews it.")
                .defineInRange("grudgeSeconds", 30, 1, 600);
        GRUDGE_TRACK_RANGE = b.comment("The zombie knows where the player that hit it is, up to this many blocks away.")
                .defineInRange("grudgeTrackRange", 100, 1, 512);
        RAGE_ENABLED = b.comment("A zombie that hears a player SHOUT becomes enraged: faster and it breaks blocks in its way.")
                .define("rageEnabled", true);
        RAGE_SECONDS = b.comment("How long the rage lasts after the last shout it heard.")
                .defineInRange("rageSeconds", 30, 1, 600);
        RAGE_SPEED_BONUS = b.comment("Extra movement speed while enraged (0.25 = 25% faster).")
                .defineInRange("rageSpeedBonus", 0.25, 0.0, 5.0);
        RAGE_BREAK_BONUS = b.comment("Extra block-breaking speed while enraged (0.75 = 75% faster).")
                .defineInRange("rageBreakSpeedBonus", 0.75, 0.0, 10.0);
        RAGE_BREAK_ENABLED = b.comment("Enraged zombies break blocks that are in their way to the player / sound (respects mobGriefing).")
                .define("rageBreakBlocks", true);
        BREAK_WHEN_NO_PATH = b.comment("Every zombie that is hunting a player / sound and has NO walkable path to it breaks the blocks in its way",
                        "(at base speed; enraged zombies are faster). If a path exists it walks instead and breaks nothing.")
                .define("breakWhenNoPath", true);
        BREAK_TICKS_PER_HARDNESS = b.comment("Base ticks a zombie needs per point of block hardness (before the rage bonus).")
                .defineInRange("breakTicksPerHardness", 60.0, 1.0, 1000.0);
        BREAK_MAX_HARDNESS = b.comment("Blocks harder than this (obsidian = 50) are never broken. Unbreakable blocks (bedrock) never are.")
                .defineInRange("breakMaxHardness", 20.0, 0.0, 100.0);
        b.pop();

        b.comment("Head-only health, water and the wall squeeze").push("body");
        HEAD_HEALTH_ENABLED = b.comment("The zombie's health is only in its head. Hits on the body (torso, arms, legs) do no damage at all: you can",
                        "shoot the whole body to pieces and it keeps coming until the HEAD has taken all of its health.")
                .define("headHealthOnly", true);
        BODY_HEAL_ENABLED = b.comment("PixelGore: the body has no health, so the pieces PixelGore breaks off a zombie slowly grow back.")
                .define("bodyHeals", true);
        BODY_HEAL_DELAY_SECONDS = b.comment("Seconds after the last hit before the body starts to heal.")
                .defineInRange("bodyHealDelaySeconds", 5, 0, 600);
        BODY_HEAL_VOXELS_PER_SECOND = b.comment("How many PixelGore voxels grow back per second (a zombie body has a few thousand).")
                .defineInRange("bodyHealVoxelsPerSecond", 12.0, 0.5, 500.0);
        BODY_HEAL_MAX_FRACTION = b.comment("A body only heals this fraction of the damage it took (0.8 = 80%).")
                .defineInRange("bodyHealMaxFraction", 0.8, 0.0, 1.0);
        FAKE_DEATH_ENABLED = b.comment("Physics fake death: a zombie that took enough body damage may fall as a PixelGore ragdoll on the SAME entity, lie there and get up again.",
                        "A hit on the head never does this (a head kill is permanent). Needs PixelGore.")
                .define("fakeDeathEnabled", true);
        FAKE_DEATH_DAMAGE = b.comment("Body damage (hit points, the damage before body hits are ignored) that has to add up before a zombie can fake its death.")
                .defineInRange("fakeDeathDamage", 8.0, 0.0, 1000.0);
        FAKE_DEATH_CHANCE = b.comment("Chance (0..1) that a body hit fells the zombie once enough damage has added up.")
                .defineInRange("fakeDeathChance", 0.35, 0.0, 1.0);
        FAKE_DEATH_MIN_SECONDS = b.comment("A fake-dead zombie lies at least this long (seconds) before it gets up.")
                .defineInRange("fakeDeathMinSeconds", 8, 1, 3600);
        FAKE_DEATH_MAX_SECONDS = b.comment("It gets up after this long at the latest (seconds).")
                .defineInRange("fakeDeathMaxSeconds", 25, 1, 3600);
        UNDREAD_CHANCE = b.comment("Fraction of zombies that are undread (0.3 = 3 of 10 zombies that spawn): body damage adds up, and when it reaches their health they die without",
                        "the head being hurt (PixelGore corpse), keep healing while dead and get up again. Needs PixelGore. A head kill is permanent.")
                .defineInRange("undreadSpawnChance", 0.3, 0.0, 1.0);   // new key: an old saved 0.1 no longer applies
        UNDREAD_REVIVE_SECONDS = b.comment("Minimum seconds an undread zombie stays down. After that it gets up as soon as its body is healed to the cap.")
                .defineInRange("undreadReviveSeconds", 10, 3, 3600);
        UNDREAD_CORPSE_HEAL_VOXELS_PER_SECOND = b.comment("How fast the body of a lying undread zombie grows back (voxels per second). It gets up when it is healed",
                        "to its cap (bodyHealMaxFraction of the damage), so this sets how long it stays down.")
                .defineInRange("undreadCorpseHealVoxelsPerSecond", 60.0, 1.0, 5000.0);
        UNDREAD_MAX_DOWN_SECONDS = b.comment("Safety limit: it gets up after this long even if the body is not healed yet.")
                .defineInRange("undreadMaxDownSeconds", 300, 10, 7200);
        UNDREAD_HEAL_MIN_SECONDS = b.comment("A lying undread zombie heals for at least this long (seconds): a lightly damaged body takes this long to heal to its cap.")
                .defineInRange("undreadHealMinSeconds", 30, 3, 3600);
        UNDREAD_HEAL_MAX_SECONDS = b.comment("A badly damaged body takes this long to heal to its cap (seconds). In between, the time scales with the damage.",
                        "The zombie never gets up before the body is healed to the cap (bodyHealMaxFraction, 80%).")
                .defineInRange("undreadHealMaxSeconds", 50, 3, 3600);
        RISE_MULTIPASS = b.comment("Draw the get-up with the zombie's own renderer, part by part (keeps resource pack / Entity Model Features models).",
                        "Turn this off if you ever see several zombies stacked in one while it gets up. Never used when PixelGore is installed.")
                .define("riseMultipass", true);
        UNDREAD_GET_UP_SECONDS = b.comment("How long the get-up animation of an undread zombie lasts (seconds; each zombie varies a little).")
                .defineInRange("undreadGetUpSeconds", 14, 4, 90);
        UNDREAD_RISE_SECONDS = b.comment("How long the get-up animation of an undread zombie lasts (twitching, head shaking, dragging itself up).")
                .defineInRange("undreadRiseSeconds", 6, 2, 30);
        HIT_DEBUG = b.comment("Debug: tells the attacking player in chat how every hit on a zombie was judged (head / body / no place).")
                .define("hitDebug", false);
        HEAD_START_FRACTION = b.comment("Where the head starts, as a fraction of the zombie's hitbox height (0.77 = the top 23% of an adult zombie).",
                        "Baby zombies use a fixed, lower value because their head is bigger.")
                .defineInRange("headStartFraction", 0.77, 0.5, 0.95);
        HEAD_DAMAGE_MULTIPLIER = b.comment("Multiplier for damage that lands on the head (1 = full damage; the health pool is the normal rolled health).")
                .defineInRange("headDamageMultiplier", 1.0, 0.0, 20.0);
        NON_LOCATIONAL_HITS_HEAD = b.comment("Damage that has no place on the body (fire, lava, explosions, drowning, falling, magic, /kill, void) counts as a hit",
                        "on the head, so zombies still burn / blow up / drown. false = such damage is ignored too (the zombie can then only die to head hits).")
                .define("nonLocationalDamageHitsHead", true);
        SWIMMER_CHANCE = b.comment("Fraction of zombies / husks that can swim (stay on the surface and swim across deep water). Fixed per zombie (from its UUID).",
                        "The others sink and walk along the bottom like vanilla zombies.")
                .defineInRange("swimmerChance", 0.6, 0.0, 1.0);
        WADE_SPEED_FACTOR = b.comment("Speed of a zombie standing in water ONE block deep, as a fraction of its normal walking speed (0.8 = only 20% slower).",
                        "Vanilla makes it about 80% slower.")
                .defineInRange("wadeSpeedFactor", 0.8, 0.05, 2.0);
        SWIM_SPEED_FACTOR = b.comment("Speed of a swimming zombie in deeper water, as a fraction of its normal walking speed.")
                .defineInRange("swimSpeedFactor", 0.5, 0.05, 2.0);
        FLOOR_ROUTING = b.comment("A zombie whose target (player / sound) is on another floor and that cannot get there with the vanilla pathfinder",
                        "walks a route found by the collision-shape search (stairs, ramps, steps) instead of standing beneath it.")
                .define("floorRouting", true);
        FLOOR_ROUTE_MAX_NODES = b.comment("Search budget (nodes) for such a route to another floor. Bigger = finds longer detours, costs more per search.")
                .defineInRange("floorRouteMaxNodes", 9000, 1000, 40000);
        WALL_SQUEEZE_ENABLED = b.comment("Client side: a zombie whose hitbox is too close to a wall is shifted away from it and turns its body sideways.",
                        "This is the wall-squeeze of Touch'n Motion, done for zombies; it moves the whole model, so it works with Fresh Animations / EMF.")
                .define("wallSqueezeEnabled", true);
        WALL_SQUEEZE_MAX_TURN = b.comment("Most the body turns sideways when pressed against a wall, in degrees (Touch'n Motion uses 68 for players).")
                .defineInRange("wallSqueezeMaxTurnDegrees", 68.0, 0.0, 90.0);
        WALL_SQUEEZE_RANGE = b.comment("Zombies further than this many blocks from the camera do not get the wall squeeze (saves frame time).")
                .defineInRange("wallSqueezeRange", 32.0, 4.0, 128.0);
        b.pop();

        b.comment("Limits and permissions for /zombieai").push("commands");
        MIN_DISTANCE = b.comment("Smallest distance the commands accept.")
                .defineInRange("minDistance", 1.0, 0.0, 1024.0);
        MAX_DISTANCE = b.comment("Largest distance the commands accept. Large values make pathfinding expensive.")
                .defineInRange("maxDistance", 128.0, 1.0, 1024.0);
        COMMAND_PERMISSION_LEVEL = b.comment("Permission level required to change settings (2 = operator, 4 = owner).")
                .defineInRange("permissionLevel", 2, 0, 4);
        b.pop();

        SPEC = b.build();
    }

    private ZombieAIConfig() {}

    public static void onConfigEvent(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            modConfig = event.getConfig();
        }
    }

    // ---- accessors (always clamped to the configured limits) ----
    public static double minDistance() { return Math.min(MIN_DISTANCE.get(), MAX_DISTANCE.get()); }
    public static double maxDistance() { return Math.max(MIN_DISTANCE.get(), MAX_DISTANCE.get()); }
    private static double clamp(double v) { return Math.max(minDistance(), Math.min(maxDistance(), v)); }

    /** Zombies are blind: sight can never be more than this many blocks. */
    public static final double MAX_SIGHT = 1.0;

    public static double sight() { return Math.min(MAX_SIGHT, clamp(SIGHT_DISTANCE.get())); }
    public static double hearing() { return clamp(HEARING_DISTANCE.get()); }

    /** Hearing range in this level: reduced while it is raining. */
    public static double hearing(Level level) {
        double h = hearing();
        return level.isRaining() ? h * RAIN_HEARING_MULTIPLIER.get() : h;
    }

    /** 1.0 normally, the rain multiplier (default 0.2) while it rains. */
    public static double rainFactor(Level level) {
        return level.isRaining() ? RAIN_HEARING_MULTIPLIER.get() : 1.0;
    }

    // ---- radio accessors ----
    public static boolean radioEnabled() { return RADIO_ENABLED.get(); }
    public static double radioRange() { return clamp(RADIO_RANGE.get()); }

    // ---- setters used by the command (caller validates the range) ----
    public static void setSight(double v) { SIGHT_DISTANCE.set(v); SPEC.save(); }
    public static void setHearing(double v) { HEARING_DISTANCE.set(v); SPEC.save(); }

    /** Re-reads the TOML file from disk. Returns false if the config file is not available. */
    public static boolean reload() {
        ModConfig mc = modConfig;
        if (mc == null || !(mc.getConfigData() instanceof CommentedFileConfig fileConfig)) {
            return false;
        }
        fileConfig.load();
        if (!SPEC.isCorrect(fileConfig)) {
            SPEC.correct(fileConfig);
        }
        SPEC.afterReload();
        return true;
    }
}
