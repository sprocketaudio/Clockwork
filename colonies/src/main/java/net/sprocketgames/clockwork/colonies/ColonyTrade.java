
package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.sprocketgames.clockwork.core.townhall.TownHallExpansion;

record ColonyTrade(long credits, Map<Integer, Identifier> exports, int territoryBonus, int workerBonus,
                   int territoryPurchases, int workerPurchases) {
    static final int SLOTS = 6;
    static final ColonyTrade EMPTY = new ColonyTrade(0, Map.of(), 0, 0, 0, 0);
    static final Codec<ColonyTrade> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.validate(value -> value >= 0 ? com.mojang.serialization.DataResult.success(value)
                    : com.mojang.serialization.DataResult.error(() -> "Trade credits cannot be negative")).optionalFieldOf("credits", 0L).forGetter(ColonyTrade::credits),
            Codec.unboundedMap(Codec.STRING.comapFlatMap(ColonyTrade::readSlot, String::valueOf), Identifier.CODEC)
                    .optionalFieldOf("exports", Map.of()).forGetter(ColonyTrade::exports),
            Codec.intRange(0, 256).optionalFieldOf("territory_bonus", 0).forGetter(ColonyTrade::territoryBonus),
            Codec.intRange(0, 128).optionalFieldOf("worker_bonus", 0).forGetter(ColonyTrade::workerBonus),
            Codec.intRange(0, 256).optionalFieldOf("territory_purchases", 0).forGetter(ColonyTrade::territoryPurchases),
            Codec.intRange(0, 128).optionalFieldOf("worker_purchases", 0).forGetter(ColonyTrade::workerPurchases)
    ).apply(instance, ColonyTrade::new));

    ColonyTrade {
        exports = Map.copyOf(exports);
    }

    private static com.mojang.serialization.DataResult<Integer> readSlot(String value) {
        return switch (value) {
            case "0", "1", "2", "3", "4", "5" -> com.mojang.serialization.DataResult.success(Integer.parseInt(value));
            default -> com.mojang.serialization.DataResult.error(() -> "Invalid export slot " + value);
        };
    }

    ColonyTrade select(int slot, @org.jspecify.annotations.Nullable Identifier item) {
        var updated = new HashMap<>(exports);
        if (item == null) updated.remove(slot);
        else updated.put(slot, item);
        return new ColonyTrade(credits, updated, territoryBonus, workerBonus, territoryPurchases, workerPurchases);
    }

    ColonyTrade earn(long value) {
        return new ColonyTrade(credits + Math.min(value, Long.MAX_VALUE - credits), exports, territoryBonus, workerBonus,
                territoryPurchases, workerPurchases);
    }

    ColonyTrade buy(long cost, int territory, int workers) {
        return new ColonyTrade(credits - cost, exports, territoryBonus + territory, workerBonus + workers,
                territoryPurchases + (territory > 0 ? 1 : 0), workerPurchases + (workers > 0 ? 1 : 0));
    }

    TownHallExpansion expansion() {
        return new TownHallExpansion(territoryBonus, workerBonus);
    }
}
