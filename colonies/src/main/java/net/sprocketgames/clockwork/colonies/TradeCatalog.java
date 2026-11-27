
package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.resource.ListenerKey;

final class TradeCatalog extends SimplePreparableReloadListener<Map<Identifier, Integer>> {
    private static final ListenerKey<TradeCatalog> KEY = ListenerKey.create(ClockworkColonies.id("trade"));
    private static final FileToIdConverter VALUES = FileToIdConverter.json("clockwork/trade/values");
    private static final int MAX_PRICE = 10000;
    private Map<Identifier, Integer> values = Map.of();
    private Map<Item, Integer> processedValues = Map.of();
    private Set<Item> products;

    static void register(AddServerReloadListenersEvent event) {
        event.addRetainedListener(KEY, new TradeCatalog());
    }

    static TradeCatalog at(ServerLevel level) {
        return level.getServer().getServerResources().managers().getListener(KEY);
    }

    Set<Item> products(ServerLevel level) {
        if (products == null) {
            var items = new HashSet<Item>();
            var mining = MineCatalog.get(level.getServer());
            mining.sources().forEach(source -> items.add(source.output()));
            mining.quarry().forEach(output -> items.add(output.item()));
            mining.plantings().forEach(planting -> planting.outputs().forEach(output -> items.add(output.item())));
            items.addAll(HusbandryCatalog.at(level).products());
            var forgeInputs = ForgeCatalog.inputsByOutput(level);
            var prices = new HashMap<Item, Integer>();
            forgeInputs.forEach((output, inputs) -> {
                int highest = inputs.stream().mapToInt(this::baseValue).max().orElse(1);
                prices.put(output, Math.min(MAX_PRICE, Math.max(1, highest) + 1));
            });
            processedValues = Map.copyOf(prices);
            items.addAll(forgeInputs.keySet());
            items.removeIf(item -> !item.getDefaultInstance().isItemEnabled(level.enabledFeatures()));
            products = Set.copyOf(items);
        }
        return products;
    }

    int value(ServerLevel level, Item item) {
        products(level);
        return values.getOrDefault(BuiltInRegistries.ITEM.getKey(item), processedValues.getOrDefault(item, 1));
    }

    private int baseValue(Item item) {
        return values.getOrDefault(BuiltInRegistries.ITEM.getKey(item), 1);
    }

    @Override
    protected Map<Identifier, Integer> prepare(ResourceManager manager, ProfilerFiller profiler) {
        var parsed = new HashMap<Identifier, Integer>();
        SimpleJsonResourceReloadListener.scanDirectory(manager, VALUES, makeConditionalOps(), Codec.intRange(0, MAX_PRICE).fieldOf("credits").codec(), parsed);
        return Map.copyOf(parsed);
    }

    @Override
    protected void apply(Map<Identifier, Integer> prices, ResourceManager manager, ProfilerFiller profiler) {
        values = prices;
        products = null;
    }
}
