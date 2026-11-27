
package net.sprocketgames.clockwork.colonies;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

final class TradeSettings {
    static final int TERRITORY_STEP = 2;
    static final int WORKERS_STEP = 2;
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue TERRITORY_LIMIT;
    private static final ModConfigSpec.IntValue WORKER_LIMIT;

    static {
        var builder = new ModConfigSpec.Builder();
        TERRITORY_LIMIT = builder.comment("Maximum territory side length from trading expansions.")
                .defineInRange("maxTerritory", 27, 3, 256);
        WORKER_LIMIT = builder.comment("Maximum admitted worker count from trading expansions.")
                .defineInRange("maxWorkers", 24, 12, 128);
        SPEC = builder.build();
    }

    private TradeSettings() {}

    static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "clockwork-trade-server.toml");
    }

    static int maxTerritory() {
        return SPEC.isLoaded() ? TERRITORY_LIMIT.get() : TERRITORY_LIMIT.getDefault();
    }

    static int maxWorkers() {
        return SPEC.isLoaded() ? WORKER_LIMIT.get() : WORKER_LIMIT.getDefault();
    }

    static long cost(boolean territory, ColonyTrade trade) {
        return territory ? 320L + 220L * trade.territoryPurchases()
                : 400L + 275L * trade.workerPurchases();
    }
}
