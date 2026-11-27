package net.sprocketgames.clockwork.core.golem;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class MaintenanceSettings {
    private static final int TICKS_PER_SECOND = 20;
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue MAX_CONDITION;
    private static final ModConfigSpec.IntValue WEAR_SECONDS;
    private static final ModConfigSpec.IntValue GEARS_AT;
    private static final ModConfigSpec.IntValue SMOKE_AT;
    private static final ModConfigSpec.IntValue FAST_SMOKE_AT;
    private static final ModConfigSpec.IntValue SMOKE_INTERVAL;
    private static final ModConfigSpec.IntValue FAST_SMOKE_INTERVAL;
    private static final ModConfigSpec.IntValue CONDITION_RESTORED;
    private static final ModConfigSpec.IntValue MAX_LUBRICATION;
    private static final ModConfigSpec.IntValue GREASE_SECONDS;
    private static final ModConfigSpec.IntValue GREASE_AT;
    private static final ModConfigSpec.IntValue LUBRICATION_RESTORED;
    private static final ModConfigSpec.IntValue DRY_SPEED;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("condition");
        MAX_CONDITION = builder.defineInRange("maximumPoints", 100, 1, 10000);
        WEAR_SECONDS = builder.defineInRange("activeSecondsPerPoint", 60, 1, 86400);
        GEARS_AT = builder.defineInRange("seekAtPercent", 15, 0, 100);
        SMOKE_AT = builder.defineInRange("smokeAtPercent", 15, 0, 100);
        FAST_SMOKE_AT = builder.defineInRange("fastSmokeAtPercent", 5, 0, 100);
        SMOKE_INTERVAL = builder.defineInRange("smokeIntervalTicks", 20, 1, 1200);
        FAST_SMOKE_INTERVAL = builder.defineInRange("fastSmokeIntervalTicks", 5, 1, 1200);
        CONDITION_RESTORED = builder.defineInRange("restoreToPercent", 100, 1, 100);
        builder.pop().push("lubrication");
        MAX_LUBRICATION = builder.defineInRange("maximumPoints", 100, 1, 10000);
        GREASE_SECONDS = builder.defineInRange("activeSecondsPerPoint", 90, 1, 86400);
        GREASE_AT = builder.defineInRange("seekAtPercent", 15, 0, 100);
        LUBRICATION_RESTORED = builder.defineInRange("restoreToPercent", 100, 1, 100);
        DRY_SPEED = builder.defineInRange("drySpeedPercent", 50, 1, 100);
        builder.pop();
        SPEC = builder.build();
    }

    private MaintenanceSettings() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "clockwork-maintenance-server.toml");
    }

    private static int value(ModConfigSpec.IntValue setting) {
        return SPEC.isLoaded() ? setting.get() : setting.getDefault();
    }

    public static int maxCondition() { return value(MAX_CONDITION); }
    public static int maxLubrication() { return value(MAX_LUBRICATION); }
    static int wearTicks() { return value(WEAR_SECONDS) * TICKS_PER_SECOND; }
    static int greaseTicks() { return value(GREASE_SECONDS) * TICKS_PER_SECOND; }

    public static boolean needsGears(int points) {
        return points == 0 || (points < restoredCondition() && points * 100 <= maxCondition() * value(GEARS_AT));
    }

    public static boolean needsGrease(int points) {
        return points < restoredLubrication() && points * 100 <= maxLubrication() * value(GREASE_AT);
    }

    public static int smokeInterval(int points) {
        if (points == 0) {
            return 1;
        }
        int maximum = maxCondition();
        int start = value(SMOKE_AT);
        if (points * 100 > maximum * start) {
            return 0;
        }
        return points * 100 <= maximum * Math.min(start, value(FAST_SMOKE_AT))
                ? value(FAST_SMOKE_INTERVAL) : value(SMOKE_INTERVAL);
    }

    public static int restoredCondition() {
        return Math.ceilDiv(maxCondition() * value(CONDITION_RESTORED), 100);
    }

    public static int restoredLubrication() {
        return Math.ceilDiv(maxLubrication() * value(LUBRICATION_RESTORED), 100);
    }

    public static double speedMultiplier(int lubrication) {
        double minimum = value(DRY_SPEED) / 100.0;
        double fraction = Math.clamp(lubrication / (double) maxLubrication(), 0.0, 1.0);
        return minimum + (1.0 - minimum) * speedProgress(fraction);
    }

    private static double speedProgress(double lubrication) {
        if (lubrication <= 0.15) {
            return lubrication * 4.0;
        }
        if (lubrication < 0.25) {
            double t = (lubrication - 0.15) / 0.10;
            return interpolate(t, 0.60, 0.80, 0.40, 0.15);
        }
        if (lubrication < 0.50) {
            double t = (lubrication - 0.25) / 0.25;
            return interpolate(t, 0.80, 1.00, 0.375, 0.0);
        }
        return 1.0;
    }

    private static double interpolate(double t, double from, double to, double startSlope, double endSlope) {
        double difference = to - from;
        return from + t * (startSlope + t * (3 * difference - 2 * startSlope - endSlope
                + t * (startSlope + endSlope - 2 * difference)));
    }
}
