package com.thestalker.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.thestalker.StalkerConfig;
import com.thestalker.entity.StalkerEntity;
import com.thestalker.events.StalkerEvents;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Test commands (operators only):
 *   /stalker peek   - normal roll-style spawn (hidden spot, may fail if no spot is found)
 *   /stalker look   - spawns one 20 blocks ahead; look at it to get the meow/nerd sound
 *   /stalker rush   - spawns one 20 blocks ahead that flies at you right away
 *   /stalker greet  - spawns one 20 blocks ahead that walks up and says hi
 *   /stalker chance [type] [percent] - shows or changes a chance (stalk, rush, greet, meow, sleep)
 */
public class StalkerCommand {
    private enum Mode { PEEK, LOOK, RUSH, GREET }

    private enum Chance {
        STALK("stalk", "chance per roll", StalkerConfig.STALK_CHANCE_PERCENT),
        RUSH("rush", "chance it rushes you when spotted", StalkerConfig.RUSH_CHANCE_PERCENT),
        GREET("greet", "chance it says hi when spotted", StalkerConfig.GREET_CHANCE_PERCENT),
        MEOW("meow", "share of meows (the rest is nerd or the extra sounds)", StalkerConfig.MEOW_SHARE_PERCENT),
        SLEEP("sleep", "chance it lies on you in bed", StalkerConfig.SLEEP_CAT_CHANCE_PERCENT);

        private final String id;
        private final String label;
        private final ForgeConfigSpec.DoubleValue value;

        Chance(String id, String label, ForgeConfigSpec.DoubleValue value) {
            this.id = id;
            this.label = label;
            this.value = value;
        }

        String describe() {
            return this.id + ": " + fmt(this.value.get()) + "% (" + this.label + ")";
        }
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, StalkerEvents events) {
        LiteralArgumentBuilder<CommandSourceStack> chance = Commands.literal("chance")
                .executes(c -> showAll(c.getSource()));
        for (Chance type : Chance.values()) {
            chance.then(Commands.literal(type.id)
                    .executes(c -> show(c.getSource(), type))
                    .then(Commands.argument("percent", DoubleArgumentType.doubleArg(0.0, 100.0))
                            .executes(c -> set(c.getSource(), type, DoubleArgumentType.getDouble(c, "percent")))));
        }

        dispatcher.register(Commands.literal("stalker")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("peek").executes(c -> run(c.getSource(), events, Mode.PEEK)))
                .then(Commands.literal("look").executes(c -> run(c.getSource(), events, Mode.LOOK)))
                .then(Commands.literal("rush").executes(c -> run(c.getSource(), events, Mode.RUSH)))
                .then(Commands.literal("greet").executes(c -> run(c.getSource(), events, Mode.GREET)))
                .then(chance));
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("\\.?0+$", "");
    }

    private static int showAll(CommandSourceStack source) {
        for (Chance type : Chance.values()) {
            source.sendSuccess(() -> Component.literal(type.describe()), false);
        }
        return Chance.values().length;
    }

    private static int show(CommandSourceStack source, Chance type) {
        source.sendSuccess(() -> Component.literal(type.describe()), false);
        return 1;
    }

    private static int set(CommandSourceStack source, Chance type, double percent) {
        boolean tooHigh = type == Chance.RUSH && percent + Chance.GREET.value.get() > 100.0
                || type == Chance.GREET && percent + Chance.RUSH.value.get() > 100.0;
        if (tooHigh) {
            source.sendFailure(Component.literal("Rush and greet chances can't add up to more than 100."));
            return 0;
        }
        type.value.set(percent);
        type.value.save();
        source.sendSuccess(() -> Component.literal("Set " + type.describe()), true);
        return 1;
    }

    private static int run(CommandSourceStack source, StalkerEvents events, Mode mode) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();

        if (mode == Mode.PEEK) {
            StalkerEntity peeked = events.spawnPeekingStalk(player, level);
            if (peeked == null) {
                source.sendFailure(Component.literal("No good hiding spot found, try again."));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("Stalker spawned."), false);
            return 1;
        }

        Vec3 look = player.getLookAngle();
        double x = player.getX() + look.x * 20.0;
        double z = player.getZ() + look.z * 20.0;
        BlockPos ground = events.findGround(level, x, player.getY(), z);
        double y = ground != null ? ground.getY() : player.getY();
        StalkerEntity stalker = events.spawnStalkerAt(level, x, y, z);
        if (stalker == null) {
            source.sendFailure(Component.literal("Could not spawn the stalker."));
            return 0;
        }
        if (mode == Mode.RUSH) {
            stalker.startRush(player);
        } else if (mode == Mode.GREET) {
            stalker.startGreet(player);
        }
        source.sendSuccess(() -> Component.literal("Stalker spawned."), false);
        return 1;
    }
}
