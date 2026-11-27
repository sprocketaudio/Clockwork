package net.sprocketgames.clockwork.colonies;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.resource.ListenerKey;
import net.sprocketgames.clockwork.core.animal.AnimalData;

final class HusbandryCatalog {
    private static final ListenerKey<Loader> KEY = ListenerKey.create(ClockworkColonies.id("husbandry"));
    private static final FileToIdConverter ANIMALS = FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "animal_pen/animals");
    private final Map<Identifier, List<Output>> species;
    private HusbandryCatalog(Map<Identifier, List<Output>> species) {
        this.species = Map.copyOf(species);
    }

    static void register(AddServerReloadListenersEvent event) {
        event.addRetainedListener(KEY, new Loader());
    }

    static HusbandryCatalog at(ServerLevel level) {
        return level.getServer().getServerResources().managers().getListener(KEY).catalog;
    }

    boolean supports(AnimalData animal) {
        return species.containsKey(animal.species());
    }

    Map<Item, Integer> pool(AnimalData first, AnimalData second) {
        var outputs = new LinkedHashMap<Item, Integer>();
        add(outputs, first);
        add(outputs, second);
        return outputs;
    }

    java.util.Set<Item> products() {
        var items = new java.util.HashSet<Item>();
        species.forEach((entity, outputs) -> {
            for (var output : outputs) {
                if (output.colorWool && entity.equals(Identifier.withDefaultNamespace("sheep"))) {
                    for (var color : net.minecraft.world.item.DyeColor.values()) {
                        var wool = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(color.getSerializedName() + "_wool"));
                        if (wool.getDefaultInstance().getCraftingRemainder() == null) items.add(wool);
                    }
                } else if (output.item.getDefaultInstance().getCraftingRemainder() == null) {
                    items.add(output.item);
                }
            }
        });
        return java.util.Set.copyOf(items);
    }

    private void add(Map<Item, Integer> pool, AnimalData animal) {
        if (animal != null) {
            for (var output : species.getOrDefault(animal.species(), List.of())) {
                Item item = output.colorWool && animal.species().equals(Identifier.withDefaultNamespace("sheep"))
                        ? BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(animal.woolColor().getSerializedName() + "_wool"))
                        : output.item;
                if (item.getDefaultInstance().getCraftingRemainder() == null) {
                    pool.merge(item, output.weight, Math::max);
                }
            }
        }
    }

    static Item choose(Map<Item, Integer> pool, RandomSource random) {
        int choice = random.nextInt(pool.values().stream().mapToInt(Integer::intValue).sum());
        for (var output : pool.entrySet()) {
            choice -= output.getValue();
            if (choice < 0) {
                return output.getKey();
            }
        }
        throw new IllegalStateException("Empty Husbandry selection");
    }

    private record Output(Item item, int weight, boolean colorWool) {
        private static final Codec<Output> CODEC = RecordCodecBuilder.<Output>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Output::item),
                Codec.intRange(1, 1000).optionalFieldOf("weight", 1).forGetter(Output::weight),
                Codec.BOOL.optionalFieldOf("color_wool", false).forGetter(Output::colorWool)
        ).apply(instance, Output::new)).validate(output -> output.item == Items.AIR || output.item == Items.MILK_BUCKET
                ? DataResult.error(() -> "Expected a material without a container remainder") : DataResult.success(output));
    }

    private record AnimalOutputs(EntityType<?> entity, List<Output> outputs) {
        private static final Codec<AnimalOutputs> CODEC = RecordCodecBuilder.<AnimalOutputs>create(instance -> instance.group(
                BuiltInRegistries.ENTITY_TYPE.byNameCodec().fieldOf("entity").forGetter(AnimalOutputs::entity),
                Output.CODEC.listOf(1, 64).fieldOf("outputs").forGetter(AnimalOutputs::outputs)
        ).apply(instance, AnimalOutputs::new)).validate(definition ->
                definition.outputs().stream().map(Output::item).distinct().count() == definition.outputs().size()
                        ? DataResult.success(definition) : DataResult.error(() -> "Duplicate Animal Pen output"));
    }

    private static final class Loader extends SimplePreparableReloadListener<HusbandryCatalog> {
        private HusbandryCatalog catalog = new HusbandryCatalog(Map.of());

        @Override
        protected HusbandryCatalog prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<Identifier, AnimalOutputs> definitions = new HashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, ANIMALS, makeConditionalOps(), AnimalOutputs.CODEC, definitions);
            Map<Identifier, List<Output>> animals = new HashMap<>();
            definitions.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                var definition = entry.getValue();
                var entity = BuiltInRegistries.ENTITY_TYPE.getKey(definition.entity());
                if (animals.putIfAbsent(entity, definition.outputs()) != null) {
                    LogUtils.getLogger().error("Skipping {}. Another Animal Pen definition already uses {}.", entry.getKey(), entity);
                }
            });
            return new HusbandryCatalog(animals);
        }

        @Override
        protected void apply(HusbandryCatalog catalog, ResourceManager manager, ProfilerFiller profiler) {
            this.catalog = catalog;
        }
    }
}
