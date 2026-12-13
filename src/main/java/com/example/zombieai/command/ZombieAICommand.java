package com.example.zombieai.command;

import com.example.zombieai.ai.HearingManager;
import com.example.zombieai.ai.HitReaction;
import com.example.zombieai.ai.UndreadEvents;
import com.example.zombieai.ai.ZombieAIEvents;
import com.example.zombieai.config.ZombieAIConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.example.zombieai.ai.PerceptionGoal;
import com.example.zombieai.ai.PerceptionUtil;
import com.example.zombieai.ai.RadioSense;
import com.example.zombieai.ai.ZombieScale;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

public final class ZombieAICommand {
    private ZombieAICommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("zombieai")
                .then(Commands.literal("sight")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> show(ctx.getSource(), "Sight", ZombieAIConfig.sight()))
                        .then(Commands.argument("distance", DoubleArgumentType.doubleArg())
                                .executes(ctx -> set(ctx.getSource(), true,
                                        DoubleArgumentType.getDouble(ctx, "distance")))))
                .then(Commands.literal("hearing")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> show(ctx.getSource(), "Hearing", ZombieAIConfig.hearing()))
                        .then(Commands.argument("distance", DoubleArgumentType.doubleArg())
                                .executes(ctx -> set(ctx.getSource(), false,
                                        DoubleArgumentType.getDouble(ctx, "distance")))))
                .then(Commands.literal("status")
                        .executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("meter")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> meter(ctx.getSource())))
                .then(Commands.literal("debug")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> debug(ctx.getSource())))
                .then(Commands.literal("testscream")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> testScream(ctx.getSource(), true))
                        .then(Commands.literal("quiet")
                                .executes(ctx -> testScream(ctx.getSource(), false))))
                .then(Commands.literal("bottleinfo")
                        .executes(ctx -> bottleInfo(ctx.getSource())))
                .then(Commands.literal("test")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> testHelp(ctx.getSource()))
                        .then(Commands.literal("undread").executes(ctx -> testUndread(ctx.getSource())))
                        .then(Commands.literal("fakedeath").executes(ctx -> testFakeDeath(ctx.getSource(), "plain"))
                                .then(Commands.literal("explosion").executes(ctx -> testFakeDeath(ctx.getSource(), "explosion")))
                                .then(Commands.literal("chest").executes(ctx -> testFakeDeath(ctx.getSource(), "chest")))
                                .then(Commands.literal("legs").executes(ctx -> testFakeDeath(ctx.getSource(), "legs")))
                                .then(Commands.literal("light").executes(ctx -> testFakeDeath(ctx.getSource(), "light"))))
                        .then(Commands.literal("crawl").executes(ctx -> testCrawl(ctx.getSource())))
                        .then(Commands.literal("scream").executes(ctx -> testScream(ctx.getSource(), false)))
                        .then(Commands.literal("screamcall").executes(ctx -> testScream(ctx.getSource(), true)))
                        .then(Commands.literal("getup1").executes(ctx -> testAnim(ctx.getSource(), "getup1")))
                        .then(Commands.literal("getup2").executes(ctx -> testAnim(ctx.getSource(), "getup2")))
                        .then(Commands.literal("getup3").executes(ctx -> testAnim(ctx.getSource(), "getup3")))
                        .then(Commands.literal("getup4").executes(ctx -> testAnim(ctx.getSource(), "getup4")))
                        .then(Commands.literal("procback").executes(ctx -> testAnim(ctx.getSource(), "procback")))
                        .then(Commands.literal("procfront").executes(ctx -> testAnim(ctx.getSource(), "procfront")))
                        .then(Commands.literal("procside").executes(ctx -> testAnim(ctx.getSource(), "procside")))
                        .then(Commands.literal("procsidefront").executes(ctx -> testAnim(ctx.getSource(), "procsidefront")))
                        .then(Commands.literal("procweird").executes(ctx -> testAnim(ctx.getSource(), "procweird")))
                        .then(Commands.literal("procweirdfront").executes(ctx -> testAnim(ctx.getSource(), "procweirdfront")))
                        .then(Commands.literal("var1stagger").executes(ctx -> testAnim(ctx.getSource(), "var1stagger")))
                        .then(Commands.literal("var2stagger").executes(ctx -> testAnim(ctx.getSource(), "var2stagger")))
                        .then(Commands.literal("var3stagger").executes(ctx -> testAnim(ctx.getSource(), "var3stagger")))
                        .then(Commands.literal("var4stagger").executes(ctx -> testAnim(ctx.getSource(), "var4stagger")))
                        .then(Commands.literal("var1fall").executes(ctx -> testAnim(ctx.getSource(), "var1fall")))
                        .then(Commands.literal("var2fall").executes(ctx -> testAnim(ctx.getSource(), "var2fall")))
                        .then(Commands.literal("var3fall").executes(ctx -> testAnim(ctx.getSource(), "var3fall")))
                        .then(Commands.literal("var4fall").executes(ctx -> testAnim(ctx.getSource(), "var4fall"))))
                .then(Commands.literal("testhit")
                        .requires(ZombieAICommand::canConfigure)
                        .then(Commands.literal("head").executes(ctx -> testHit(ctx.getSource(), 0.90, -1.0, 0.0, 0.0)))
                        .then(Commands.literal("rshoulder").executes(ctx -> testHit(ctx.getSource(), 0.68, -1.0, 0.0, 0.25)))
                        .then(Commands.literal("lshoulder").executes(ctx -> testHit(ctx.getSource(), 0.68, -1.0, 0.0, -0.25)))
                        .then(Commands.literal("torso").executes(ctx -> testHit(ctx.getSource(), 0.55, -1.0, 0.0, 0.0))))
                .then(Commands.literal("reload")
                        .requires(ZombieAICommand::canConfigure)
                        .executes(ctx -> reload(ctx.getSource()))));
    }

    /** /voice calibrate: open to every player (no operator permission needed). */
    public static void registerVoice(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("voice")
                .then(Commands.literal("calibrate")
                        .executes(ctx -> calibrate(ctx.getSource()))));
    }

    /**
     * /zombieai testscream [quiet]: spawns a (fire-resistant) zombie 4 blocks in front of you that does the full
     * scream at once: head up to the sky, then the shaking scream. Without "quiet" it also calls the zombies within
     * screamRadius, like a real scream.
     */
    private static int testScream(CommandSourceStack src, boolean callsPack) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double fx = look.x;
        double fz = look.z;
        double len = Math.sqrt(fx * fx + fz * fz);
        if (len < 1.0E-4) { fx = 0.0; fz = 1.0; len = 1.0; }
        fx /= len;
        fz /= len;
        boolean placed = false;
        for (double d = 4.0; d >= 0.0 && !placed; d -= 1.0) {
            z.moveTo(player.getX() + fx * d, player.getY(), player.getZ() + fz * d);
            placed = level.noCollision(z);
        }
        float yaw = (float) (net.minecraft.util.Mth.atan2(player.getZ() - z.getZ(), player.getX() - z.getX())
                * 57.2957795) - 90.0F;
        z.setYRot(yaw);
        z.setYHeadRot(yaw);
        z.yBodyRot = yaw;
        z.setPersistenceRequired();
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));
        level.addFreshEntity(z);   // the mod's goals are installed when it joins the level

        PerceptionGoal g = PerceptionGoal.of(z);
        if (g == null) {
            src.sendFailure(Component.literal("The test zombie has no ZombieAI goals (is the mod active for it?)."));
            return 0;
        }
        g.startScream(callsPack);
        src.sendSuccess(() -> Component.literal("Test zombie spawned in front of you and screaming"
                + (callsPack ? " (calls zombies within " + ZombieAIConfig.SCREAM_RADIUS.get() + " blocks)."
                : " (quiet: nobody is called).")), false);
        return 1;
    }

    /** /zombieai bottleinfo: shows the id of the block you look at and of the item in your hand, and whether they count as bottles. */
    private static int bottleInfo(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        net.minecraft.world.phys.HitResult hr = player.pick(6.0D, 1.0F, false);
        String blockText = "no block";
        if (hr instanceof net.minecraft.world.phys.BlockHitResult bhr && hr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            net.minecraft.world.level.block.state.BlockState st = player.serverLevel().getBlockState(bhr.getBlockPos());
            blockText = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(st.getBlock()) + " -> bottle: "
                    + com.example.zombieai.ai.Bottles.isBottleBlock(st);
        }
        net.minecraft.world.item.ItemStack held = player.getMainHandItem();
        String itemText = held.isEmpty() ? "empty hand" : net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(held.getItem())
                + " -> bottle: " + com.example.zombieai.ai.Bottles.isBottleItem(held);
        String text = "Block: " + blockText + " | Hand: " + itemText + " | bottles enabled: " + ZombieAIConfig.BOTTLES_ENABLED.get();
        src.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /**
     * /zombieai testhit head|rshoulder|lshoulder|torso|legfront|legback: spawns a zombie facing you and hits it
     * there (dF -1 = the hit comes from its front, +1 = from behind) to look at the reaction without a weapon.
     */
    private static int testHit(CommandSourceStack src, double h, double dF, double dR, double lateral) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double len = Math.max(1.0E-4, Math.sqrt(look.x * look.x + look.z * look.z));
        z.moveTo(player.getX() + look.x / len * 4.0, player.getY(), player.getZ() + look.z / len * 4.0);
        float yaw = (float) (net.minecraft.util.Mth.atan2(player.getZ() - z.getZ(), player.getX() - z.getX())
                * 57.2957795) - 90.0F;
        z.setYRot(yaw);
        z.setYHeadRot(yaw);
        z.yBodyRot = yaw;
        z.setPersistenceRequired();
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));
        level.addFreshEntity(z);
        HitReaction.apply(z, h, dF, dR, lateral, 6.0F);
        src.sendSuccess(() -> Component.literal("Test zombie spawned and hit."), false);
        return 1;
    }

    private static final String TEST_HELP = "/zombieai test <name>: getup1 (normal, on the back), getup2 (on the stomach), "
            + "getup3 (broken legs, back), getup4 (broken legs, stomach); var1stagger..var4stagger and var1fall..var4fall; procback, procfront, procside, procsidefront (the procedural get-up) "
            + "(var1 = shot from the front = the default, var2 = from its right, var3 = from its left, var4 = from behind); "
            + "scream, screamcall (the scream calls the zombies around), undread, crawl (a zombie without a leg: it gets up when the leg has regrown).";

    private static int testHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal(TEST_HELP), false);
        return 1;
    }

    /**
     * /zombieai test getup1..4 | var1stagger..var4stagger | var1fall..var4fall: spawns a (fire-resistant) zombie 4 blocks in
     * front of you, facing you, that does that animation. The stagger / fall start a moment after it appears.
     */
    private static int testAnim(CommandSourceStack src, String name) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double len = Math.max(1.0E-4, Math.sqrt(look.x * look.x + look.z * look.z));
        double fx = look.x / len, fz = look.z / len;
        boolean placed = false;
        for (double d = 4.0; d >= 0.0 && !placed; d -= 1.0) {
            z.moveTo(player.getX() + fx * d, player.getY(), player.getZ() + fz * d);
            placed = level.noCollision(z);
        }
        float yaw = (float) (net.minecraft.util.Mth.atan2(player.getZ() - z.getZ(), player.getX() - z.getX())
                * 57.2957795) - 90.0F;
        z.setYRot(yaw);
        z.setYHeadRot(yaw);
        z.yBodyRot = yaw;
        z.setPersistenceRequired();
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));

        if (name.startsWith("proc")) {
            // the procedural get-up: on the back / on the stomach, or lying turned onto its side (random side each time)
            boolean fr = name.equals("procfront") || name.equals("procsidefront") || name.equals("procweirdfront");
            float roll = name.contains("side") ? (level.random.nextBoolean() ? 1.0F : -1.0F) * (55.0F + level.random.nextInt(35)) : 0.0F;
            float[] limbs = null;
            if (name.startsWith("procweird")) {
                // a ragdoll that fell badly: arms and legs flung into odd positions, head turned, torso a little off
                java.util.Random rr = new java.util.Random(level.random.nextLong());
                float base = fr ? -90.0F : 90.0F;
                limbs = new float[]{base + (rr.nextFloat() - 0.5F) * 24.0F, base + (rr.nextFloat() - 0.5F) * 90.0F,
                        -120.0F + rr.nextFloat() * 280.0F, -120.0F + rr.nextFloat() * 280.0F, (rr.nextFloat() - 0.5F) * 160.0F, (rr.nextFloat() - 0.5F) * 160.0F,
                        base + (rr.nextFloat() - 0.5F) * 120.0F, base + (rr.nextFloat() - 0.5F) * 120.0F, (rr.nextFloat() - 0.5F) * 70.0F, (rr.nextFloat() - 0.5F) * 70.0F,
                        (rr.nextFloat() - 0.5F) * 80.0F, (rr.nextFloat() - 0.5F) * 50.0F};   // + head turned / tilted on the neck
            }
            if (!UndreadEvents.testGetUp(level, z, yaw, fr ? com.example.zombieai.ai.RiseMath.PROC_FRONT : com.example.zombieai.ai.RiseMath.PROC_BACK, roll, limbs)) {
                src.sendFailure(Component.literal("Could not start the get-up."));
                return 0;
            }
        } else if (name.startsWith("getup")) {
            int variant = new int[]{com.example.zombieai.ai.RiseMath.PROC_BACK, com.example.zombieai.ai.RiseMath.PROC_FRONT,
                    com.example.zombieai.ai.RiseMath.PROC_BROKEN, com.example.zombieai.ai.RiseMath.PROC_BROKEN}[Math.max(0, Math.min(3, Integer.parseInt(name.substring(5)) - 1))];   // no scripted get-ups any more
            if (!UndreadEvents.testGetUp(level, z, yaw, variant)) {
                src.sendFailure(Component.literal("Could not start the get-up."));
                return 0;
            }
        } else {
            boolean fall = name.endsWith("fall");
            int v = Integer.parseInt(name.substring(3, 4));   // var1..var4
            com.example.zombieai.ai.HitDirection dir = v == 2 ? com.example.zombieai.ai.HitDirection.FROM_RIGHT
                    : v == 3 ? com.example.zombieai.ai.HitDirection.FROM_LEFT
                    : v == 4 ? com.example.zombieai.ai.HitDirection.FROM_BEHIND : com.example.zombieai.ai.HitDirection.DEFAULT;
            level.addFreshEntity(z);   // the mod's goals are installed when it joins the level
            com.example.zombieai.ai.HeadStagger.test(z, dir, fall);
        }
        src.sendSuccess(() -> Component.literal("Test zombie spawned: " + name + "."), false);
        return 1;
    }

    /** /zombieai test undread: spawns an undread zombie 4 blocks in front of you. */
    /** Summons a zombie that falls as a physics ragdoll at once (the same entity), lies for a while and gets up from its pose. */
    private static int testFakeDeath(CommandSourceStack src, String kind) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double len = Math.max(1.0E-4, Math.sqrt(look.x * look.x + look.z * look.z));
        z.moveTo(player.getX() + look.x / len * 4.0, player.getY(), player.getZ() + look.z / len * 4.0, player.getYRot() + 180.0F, 0.0F);
        z.setPersistenceRequired();
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));
        level.addFreshEntity(z);
        // the kinds mimic how a real hit would have felled it: the push, the spin and what it does to the get-up
        double sp = 0.28, upv = 0.07, spin = (level.getRandom().nextDouble() - 0.5) * 0.4;
        int fctx = 0;
        switch (kind) {
            case "explosion" -> { sp = 0.5; upv = 0.45; spin = 0.5; fctx = com.example.zombieai.ai.FakeDeath.CTX_DAZED; }
            case "chest" -> { sp = 0.34; upv = 0.06; fctx = com.example.zombieai.ai.FakeDeath.CTX_WINDED; }
            case "legs" -> { sp = 0.16; upv = 0.18; spin = 0.45; }
            case "light" -> { sp = 0.12; upv = 0.05; fctx = com.example.zombieai.ai.FakeDeath.CTX_HURRIED; }
            default -> { }
        }
        net.minecraft.world.phys.Vec3 push = new net.minecraft.world.phys.Vec3(look.x / len * sp, upv, look.z / len * sp);
        boolean ok = com.example.zombieai.ai.FakeDeath.begin(z, push, spin, fctx);
        src.sendSuccess(() -> Component.literal(ok
                ? "Zombie spawned and fell as a PixelGore ragdoll (same entity). It gets up after a while."
                : "The zombie spawned, but the ragdoll could not be made: " + com.example.zombieai.ai.BodyHeal.statusText() + " (see the log: [fakedeath])"), false);
        return ok ? 1 : 0;
    }

    private static int testUndread(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double len = Math.max(1.0E-4, Math.sqrt(look.x * look.x + look.z * look.z));
        z.moveTo(player.getX() + look.x / len * 4.0, player.getY(), player.getZ() + look.z / len * 4.0);
        z.setPersistenceRequired();
        z.getPersistentData().putBoolean(UndreadEvents.K_UNDREAD, true);
        z.getPersistentData().putBoolean("zombieai_testdbg", true);   // this one reports every hit and step in chat
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));
        level.addFreshEntity(z);
        src.sendSuccess(() -> Component.literal("Undread zombie spawned. Shoot its body until the damage adds up to its health ("
                + (int) z.getMaxHealth() + "): it dies, heals, and gets up. [build 21] " + com.example.zombieai.ai.BodyHeal.statusText()
                + ". (Turn on hitDebug in the config to see each step in chat.)"), false);
        return 1;
    }

    /** /zombieai test crawl: a zombie 4 blocks in front of you that has lost a leg. It should get up by itself after a while. */
    private static int testCrawl(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        if (z == null) {
            src.sendFailure(Component.literal("Could not create a zombie."));
            return 0;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        double len = Math.max(1.0E-4, Math.sqrt(look.x * look.x + look.z * look.z));
        z.moveTo(player.getX() + look.x / len * 4.0, player.getY(), player.getZ() + look.z / len * 4.0);
        z.setPersistenceRequired();
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 60 * 5, 0, false, false));
        level.addFreshEntity(z);
        boolean crawls = com.example.zombieai.ai.BodyHeal.makeCrawler(z);
        src.sendSuccess(() -> Component.literal(crawls
                ? "Crawling zombie spawned (a leg is gone). It should get up when the leg has regrown; the log shows [crawl] lines."
                : "Zombie spawned but it does not crawl: " + com.example.zombieai.ai.BodyHeal.statusText()), false);
        return 1;
    }

    private static boolean canConfigure(CommandSourceStack src) {
        return src.hasPermission(ZombieAIConfig.COMMAND_PERMISSION_LEVEL.get());
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static int show(CommandSourceStack src, String label, double value) {
        src.sendSuccess(() -> Component.literal(label + " distance is " + fmt(value) + " blocks."), false);
        return 1;
    }

    private static int set(CommandSourceStack src, boolean sight, double value) {
        double min = ZombieAIConfig.minDistance();
        double max = ZombieAIConfig.maxDistance();
        String name = sight ? "sight" : "hearing";

        if (sight) {
            src.sendFailure(Component.literal("Zombies are blind: sight is fixed at "
                    + fmt(ZombieAIConfig.MAX_SIGHT) + " block (line of sight needed). Use /zombieai hearing instead."));
            return 0;
        }

        if (!Double.isFinite(value) || value < min || value > max) {
            src.sendFailure(Component.literal("Invalid " + name + " distance. Allowed range: "
                    + fmt(min) + " to " + fmt(max) + " blocks."));
            return 0;
        }
        try {
            if (sight) ZombieAIConfig.setSight(value);
            else ZombieAIConfig.setHearing(value);
        } catch (RuntimeException ex) {
            src.sendFailure(Component.literal("Could not save the config file: " + ex.getMessage()));
            return 0;
        }
        ZombieAIEvents.refreshAll(src.getServer());
        src.sendSuccess(() -> Component.literal("Zombie " + name + " distance set to " + fmt(value)
                + " blocks (applied to all zombies and husks, saved to config)."), true);
        return 1;
    }

    private static int status(CommandSourceStack src) {
        String voice = HearingManager.voiceChatPluginLoaded
                ? "Simple Voice Chat detected" : "Simple Voice Chat NOT detected (hearing inactive)";
        src.sendSuccess(() -> Component.literal(
                "Zombie AI status:\n"
                        + " Sight: " + fmt(ZombieAIConfig.sight()) + " blocks\n"
                        + " Hearing: " + fmt(ZombieAIConfig.hearing()) + " blocks ("
                        + fmt(ZombieAIConfig.WALL_ATTENUATION.get()) + " extra per solid block)\n"
                        + " Voice: whisper (up to " + fmt(HearingManager.WHISPER_LIMIT_DB) + " dB) " + fmt(ZombieAIConfig.WHISPER_RANGE.get()) + ", talking " + fmt(ZombieAIConfig.hearing())
                        + ", shouting (above " + fmt(HearingManager.SHOUT_LIMIT_DB) + " dB) " + fmt(ZombieAIConfig.SHOUT_RANGE.get()) + " blocks\n"
                        + " Radios/speakers: " + (ZombieAIConfig.radioEnabled()
                                ? fmt(ZombieAIConfig.radioRange()) + " blocks" : "off") + "\n"
                        + " Noise priority: gunshot > shout > radio > normal talking/sprint > walk/whisper\n"
                        + " Limits: " + fmt(ZombieAIConfig.minDistance()) + " - " + fmt(ZombieAIConfig.maxDistance()) + " blocks\n"
                        + " " + voice), false);
        return 1;
    }

    private static int reload(CommandSourceStack src) {
        boolean ok;
        try {
            ok = ZombieAIConfig.reload();
        } catch (RuntimeException ex) {
            src.sendFailure(Component.literal("Reload failed: " + ex.getMessage()));
            return 0;
        }
        if (!ok) {
            src.sendFailure(Component.literal("Config reload is not available (config not loaded from a file)."));
            return 0;
        }
        ZombieAIEvents.refreshAll(src.getServer());
        src.sendSuccess(() -> Component.literal("Zombie AI config reloaded. Sight "
                + fmt(ZombieAIConfig.sight()) + ", hearing " + fmt(ZombieAIConfig.hearing()) + " blocks."), true);
        return 1;
    }

    /** Guided calibration: whisper, then normal voice, then shout (about 20 seconds). */
    private static int calibrate(CommandSourceStack src) {
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.literal("Run this command as a player."));
            return 0;
        }
        HearingManager.startCalibration(player);
        src.sendSuccess(() -> Component.literal("Voice calibration started (about 20 seconds). Follow the prompts above "
                + "your hotbar: whisper, then talk normally, then shout. Keep voice chat on and keep talking during each step."), false);
        return 1;
    }

    /** Live mic loudness meter (action bar). */
    private static int meter(CommandSourceStack src) {
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.literal("Run this command as a player."));
            return 0;
        }
        boolean on = HearingManager.toggleMeter(player.getUUID());
        src.sendSuccess(() -> Component.literal(on
                ? "Mic meter ON: it shows above your hotbar while you talk. Run /zombieai meter again to turn it off."
                : "Mic meter OFF."), false);
        return 1;
    }

    private static int debug(CommandSourceStack src) {
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.literal("Run this command as a player."));
            return 0;
        }
        StringBuilder sb = new StringBuilder("Zombie AI debug:\n");

        // Step 1: is the server receiving mic packets at all?
        sb.append(" [1] Mic packets seen by server: ").append(HearingManager.totalPackets()).append("\n");
        long ago = HearingManager.millisSinceLastPacket(player.getUUID());
        sb.append(" [1] Packets from YOU: ")
                .append(ago < 0 ? "NONE recorded (talk, then run this again within 1-2 seconds)"
                        : "last one " + ago + " ms ago").append("\n");

        // Step 2: are you counted as an active speaker?
        boolean active = HearingManager.speakers().contains(player);
        sb.append(" [2] Counted as active speaker: ").append(active ? "yes" : "NO");
        if (player.isCreative() || player.isSpectator()) {
            sb.append("  <-- you are in creative/spectator, switch to survival");
        }
        sb.append("\n");

        // Step 3: what does the nearest zombie/husk think?
        ServerLevel level = player.serverLevel();
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(64), ZombieScale::applies);
        Mob nearest = null;
        for (Mob m : mobs) {
            if (nearest == null || m.distanceToSqr(player) < nearest.distanceToSqr(player)) nearest = m;
        }
        if (nearest == null) {
            sb.append(" [3] No zombie/husk within 64 blocks.");
        } else {
            PerceptionGoal goal = null;
            for (WrappedGoal w : nearest.targetSelector.getAvailableGoals()) {
                if (w.getGoal() instanceof PerceptionGoal g) goal = g;
            }
            double dist = nearest.distanceTo(player);
            int walls = PerceptionUtil.countOccluders(level, nearest.getEyePosition(), player.getEyePosition());
            double effective = dist + walls * ZombieAIConfig.WALL_ATTENUATION.get();
            sb.append(" [3] Nearest ").append(nearest.getType().getDescriptionId().replace("entity.minecraft.", ""))
                    .append(": distance ").append(fmt(dist))
                    .append(", solid blocks between ").append(walls)
                    .append(", effective ").append(fmt(effective))
                    .append(" vs your voice range ").append(fmt(HearingManager.rangeFor(player, level)))
                    .append(effective <= HearingManager.rangeFor(player, level) ? " (AUDIBLE)" : " (too far/muffled)").append("\n");
            sb.append(" [3] AI installed: ").append(goal != null ? "yes" : "NO (mod goal missing!)")
                    .append(", target: ").append(nearest.getTarget() != null
                            ? nearest.getTarget().getType().getDescriptionId() + " (hearing is skipped)" : "none")
                    .append(", investigating: ").append(goal != null && goal.hasInvestigation() ? "yes" : "no");
        }
        sb.append("\n [4] Speaker/radio sound packets seen by server: ").append(RadioSense.totalPackets())
                .append(", playing right now: ").append(RadioSense.sources().size());
        String out = sb.toString();
        src.sendSuccess(() -> Component.literal(out), false);
        return 1;
    }
}
