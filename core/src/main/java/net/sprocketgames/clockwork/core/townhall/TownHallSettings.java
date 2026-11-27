package net.sprocketgames.clockwork.core.townhall;

import java.util.List;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class TownHallSettings {
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<List<Integer>> TERRITORY;

    static {
        var builder = new ModConfigSpec.Builder();
        TERRITORY = builder.comment("Side lengths for Town Hall Levels 1, 2 and 3. Level 3 sets the reserved area.")
                .worldRestart().define("territory", List.of(9, 12, 15), TownHallSettings::validTerritory);
        SPEC = builder.build();
    }

    private TownHallSettings() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "clockwork-town-hall-server.toml");
    }

    static int territory(int level) {
        var values = SPEC.isLoaded() ? TERRITORY.get() : TERRITORY.getDefault();
        return values.get(level - 1);
    }

    private static boolean validTerritory(Object value) {
        if (!(value instanceof List<?> sizes) || sizes.size() != TownHallData.MAX_LEVEL) {
            return false;
        }
        int previous = 2;
        for (Object entry : sizes) {
            if (!(entry instanceof Integer size) || size <= previous || size > 256) {
                return false;
            }
            previous = size;
        }
        return true;
    }
}
