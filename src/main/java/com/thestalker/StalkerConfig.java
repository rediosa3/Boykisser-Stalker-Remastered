package com.thestalker;

import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

/** Everything tunable lives in config/stalker-common.toml after the first launch. */
public class StalkerConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue ROLL_INTERVAL_SECONDS;
    public static final ForgeConfigSpec.DoubleValue STALK_CHANCE_PERCENT;
    public static final ForgeConfigSpec.IntValue MAX_LIGHT_LEVEL;
    public static final ForgeConfigSpec.BooleanValue NIGHT_ONLY;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ALLOWED_DIMENSIONS;
    public static final ForgeConfigSpec.DoubleValue LOOK_ANGLE_DEGREES;
    public static final ForgeConfigSpec.DoubleValue RUSH_CHANCE_PERCENT;
    public static final ForgeConfigSpec.DoubleValue GREET_CHANCE_PERCENT;
    public static final ForgeConfigSpec.DoubleValue MEOW_SHARE_PERCENT;
    public static final ForgeConfigSpec.DoubleValue SLEEP_CAT_CHANCE_PERCENT;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Stalker spawning").push("stalk");
        ROLL_INTERVAL_SECONDS = b.comment("Seconds between spawn rolls, counted separately for each player.")
                .defineInRange("roll_interval_seconds", 60, 5, 3600);
        STALK_CHANCE_PERCENT = b.comment("Chance (percent) per roll that a stalker appears for that player. 5 = about 3 per hour, 20 = about 12 per hour.")
                .defineInRange("chance_percent_per_roll", 5.0, 0.0, 100.0);
        b.pop();

        b.comment("Where and when random stalkers can appear (the sleeping stalker ignores these)").push("conditions");
        MAX_LIGHT_LEVEL = b.comment("Highest light level allowed at the stalker's spot. 7 = dark places only (caves, night, deep forest). 15 = no limit.")
                .defineInRange("max_light_level", 7, 0, 15);
        NIGHT_ONLY = b.comment("Only roll at night (ignored in dimensions without a day cycle).")
                .define("night_only", false);
        ALLOWED_DIMENSIONS = b.comment("Dimension ids it may appear in, for example [\"minecraft:overworld\"]. Empty list = every dimension.")
                .defineListAllowEmpty("allowed_dimensions", List.of(), o -> o instanceof String);
        b.pop();

        b.comment("When a player looks at the stalker").push("spotted");
        LOOK_ANGLE_DEGREES = b.comment("How directly you must look at it. Smaller = must stare at it.")
                .defineInRange("look_angle_degrees", 30.0, 5.0, 90.0);
        RUSH_CHANCE_PERCENT = b.comment("Chance (percent) it flies straight at you with the phonk loop.")
                .defineInRange("rush_chance_percent", 3.0, 0.0, 100.0);
        GREET_CHANCE_PERCENT = b.comment("Chance (percent) it walks up, says hi, and vanishes. Rush + greet must stay under 100.")
                .defineInRange("greet_chance_percent", 5.0, 0.0, 100.0);
        MEOW_SHARE_PERCENT = b.comment("Otherwise it plays a sound: this percent meow, the rest is nerd or one of the extra sounds.")
                .defineInRange("meow_share_percent", 70.0, 0.0, 100.0);
        b.pop();

        b.comment("While sleeping").push("sleeping");
        SLEEP_CAT_CHANCE_PERCENT = b.comment("Chance (percent) each time you lie down in a bed that a stalker curls up on your legs until you wake.")
                .defineInRange("sleep_cat_chance_percent", 10.0, 0.0, 100.0);
        b.pop();

        SPEC = b.build();
    }
}
