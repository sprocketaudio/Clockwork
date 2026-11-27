package net.sprocketgames.clockwork.colonies;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.resource.ListenerKey;
import org.jspecify.annotations.Nullable;

public final class MineCatalog {
    private static final Identifier BASICS = ClockworkColonies.id("basic");
    private static final Identifier DEFAULT_QUARRY = ClockworkColonies.id("default");
    private static final ListenerKey<Loader> KEY = ListenerKey.create(ClockworkColonies.id("mining"));
    private static final MineCatalog EMPTY = new MineCatalog(Map.of(), Map.of(), Map.of(), List.of(), ProductionBoost.Settings.DEFAULT);
    private final List<Material> basics;
    private final List<QuarryOutput> quarry;
    private final Map<Item, List<Material>> machinery;
    private final Sync sources;
    final ProductionBoost.Settings production;
    private final Map<Identifier, WorkplaceUpgrades.Thresholds> upgrades;

    WorkplaceUpgrades.Thresholds upgrades(FacilityKind kind) {
        return upgrades.getOrDefault(kind.skillId(), switch (kind) {
            case MINE, QUARRY, FORGE, HUSBANDRY -> WorkplaceUpgrades.Thresholds.INDUSTRIAL;
            case REPAIR_STATION -> WorkplaceUpgrades.Thresholds.REPAIR_STATION;
            default -> WorkplaceUpgrades.Thresholds.STANDARD;
        });
    }

    private final Map<Item, Planting> plantings;

    public @Nullable Planting planting(FacilityKind kind, Item item) {
        return findPlanting(plantings, kind, item);
    }

    private static @Nullable Planting findPlanting(Map<Item, Planting> plants, FacilityKind kind, Item item) {
        var planting = plants.get(item);
        return planting != null && planting.appearance().workplace() == kind ? planting : null;
    }

    private MineCatalog(Map<Identifier, Group> groups, Map<Identifier, WorkplaceUpgrades.Thresholds> upgrades,
                        Map<Item, Planting> plantings, List<QuarryOutput> quarry,
                        ProductionBoost.Settings production) {
        this.production = production;
        this.quarry = List.copyOf(quarry);
        this.plantings = Map.copyOf(plantings);
        this.upgrades = Map.copyOf(upgrades);
        var basic = groups.get(BASICS);
        basics = basic == null ? List.of() : basic.outputs();
        Map<Item, SequencedMap<Item, Material>> machines = new LinkedHashMap<>();
        groups.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entry.getValue().machine().ifPresent(machine ->
                        merge(machines.computeIfAbsent(machine, ignored -> new LinkedHashMap<>()), entry.getValue().outputs())));
        Map<Item, List<Material>> machineOutputs = new LinkedHashMap<>();
        machines.forEach((machine, materials) -> {
            if (!materials.isEmpty()) {
                machineOutputs.put(machine, List.copyOf(materials.values()));
            }
        });
        machinery = java.util.Collections.unmodifiableMap(machineOutputs);

        var routes = new ArrayList<Source>();
        basics.forEach(material -> routes.add(new Source(material.item(), Optional.empty())));
        machinery.forEach((machine, materials) -> materials.forEach(material ->
                routes.add(new Source(material.item(), Optional.of(machine)))));
        sources = new Sync(List.copyOf(routes), List.copyOf(plantings.values()),
                quarry.stream().map(QuarryOutput::item).toList());
    }

    public static MineCatalog get(MinecraftServer server) {
        return server.getServerResources().managers().getListener(KEY).catalog;
    }

    static void addReloadListener(AddServerReloadListenersEvent event) {
        event.addRetainedListener(KEY, new Loader());
    }

    static void sync(OnDatapackSyncEvent event) {
        var packet = get(event.getPlayerList().getServer()).sources;
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, packet));
    }

    public boolean accepts(Item item) {
        return machinery.containsKey(item);
    }

    List<Source> sources() {
        return sources.sources();
    }

    public List<Planting> plantings() {
        return sources.plantings();
    }

    public List<QuarryOutput> quarry() {
        return quarry;
    }

    List<Material> resolve(List<Item> machines) {
        SequencedMap<Item, Material> pool = new LinkedHashMap<>();
        merge(pool, basics);
        for (var machine : machines) {
            merge(pool, machinery.getOrDefault(machine, List.of()));
        }
        return List.copyOf(pool.values());
    }

    private static void merge(Map<Item, Material> result, List<Material> materials) {
        for (var material : materials) {
            result.merge(material.item(), material, (first, extra) -> new Material(first.item(),
                    Math.max(first.weight(), extra.weight()),
                    first.sources().isEmpty() || extra.sources().isEmpty() ? List.of()
                            : java.util.stream.Stream.concat(first.sources().stream(), extra.sources().stream()).distinct().toList()));
        }
    }

    private static boolean canHarvest(ItemStack tool, Block block) {
        var state = block.defaultBlockState();
        return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
    }

    public record QuarryOutput(Item item, Block source) {
        private static final Codec<QuarryOutput> CODEC = RecordCodecBuilder.<QuarryOutput>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(QuarryOutput::item),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("requires_tool_for").forGetter(output -> Optional.of(output.source))
        ).apply(instance, (item, source) -> new QuarryOutput(item, source.orElseGet(() -> Block.byItem(item)))))
                .validate(output -> output.item == Items.AIR || output.source.defaultBlockState().isAir()
                        ? DataResult.error(() -> "Quarry output needs an item and a block for the tool check")
                        : DataResult.success(output));

        public boolean canHarvest(ItemStack tool) {
            return MineCatalog.canHarvest(tool, source);
        }
    }

    public record Material(Item item, int weight, List<Block> sources) {
        private static final Codec<Material> CODEC = RecordCodecBuilder.<Material>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Material::item),
                Codec.intRange(1, 64).optionalFieldOf("weight", 1).forGetter(Material::weight),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("requires_tool_for")
                        .forGetter(material -> material.sources().stream().findFirst())
        ).apply(instance, (item, weight, block) -> new Material(item, weight, block.stream().toList())))
                .validate(material -> material.item == Items.AIR || material.sources.contains(Blocks.AIR)
                        ? DataResult.error(() -> "Mine output and its tool check must not be air")
                        : DataResult.success(material));

        boolean canHarvest(ItemStack tool) {
            return sources.isEmpty() || sources.stream().anyMatch(block -> MineCatalog.canHarvest(tool, block));
        }
    }

    private record Group(Optional<Item> machine, List<Material> outputs) {
        private static final Codec<Group> CODEC = RecordCodecBuilder.<Group>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("machine").forGetter(Group::machine),
                Material.CODEC.listOf(0, 256).fieldOf("outputs").forGetter(Group::outputs)
        ).apply(instance, Group::new)).validate(group -> group.machine().filter(item -> item == Items.AIR).isPresent()
                || group.outputs().stream().map(Material::item).distinct().count() != group.outputs().size()
                ? DataResult.error(() -> "Mining group has an air machine or duplicate output")
                : DataResult.success(group));
    }

    private static final class Loader extends SimplePreparableReloadListener<MineCatalog> {
        private MineCatalog catalog = EMPTY;

        @Override
        protected MineCatalog prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<Identifier, Group> groups = new LinkedHashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "mine/outputs"), makeConditionalOps(), Group.CODEC, groups);
            groups.entrySet().removeIf(entry -> {
                if (entry.getKey().equals(BASICS) == entry.getValue().machine().isEmpty()) {
                    return false;
                }
                LogUtils.getLogger().error("Skipping mining group {}. Only {} can omit its machine.", entry.getKey(), BASICS);
                return true;
            });
            Map<Identifier, WorkplaceUpgrades.Thresholds> levels = new LinkedHashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "upgrades"), makeConditionalOps(),
                    WorkplaceUpgrades.Thresholds.CODEC, levels);
            Map<Identifier, Planting> plantingData = new LinkedHashMap<>();
            loadPlantings(manager, "farm/crops", FacilityKind.FARM, plantingData);
            loadPlantings(manager, "lumberyard/trees", FacilityKind.LUMBERYARD, plantingData);
            Map<Item, Planting> plantings = new LinkedHashMap<>();
            plantingData.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                var planting = entry.getValue();
                if (plantings.putIfAbsent(planting.input(), planting) != null) {
                    LogUtils.getLogger().error("Skipping planting {}. Another definition already uses {}.",
                            entry.getKey(), BuiltInRegistries.ITEM.getKey(planting.input()));
                }
            });
            var quarry = loadQuarry(manager);
            Map<Identifier, ProductionBoost.Settings> production = new LinkedHashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "settings"),
                    makeConditionalOps(), ProductionBoost.Settings.CODEC, production);
            return new MineCatalog(groups, levels, plantings, quarry,
                    production.getOrDefault(ClockworkColonies.id("production"), ProductionBoost.Settings.DEFAULT));
        }

        private void loadPlantings(ResourceManager manager, String folder, FacilityKind kind, Map<Identifier, Planting> all) {
            Map<Identifier, Planting> definitions = new LinkedHashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + folder),
                    makeConditionalOps(), Planting.CODEC, definitions);
            definitions.forEach((id, planting) -> {
                if (planting.appearance().workplace() != kind) {
                    LogUtils.getLogger().error("Skipping planting {} in {}. Crops omit 'tree' and trees require it.", id, folder);
                } else {
                    all.put(id.withPrefix(kind.getSerializedName() + "/"), planting);
                }
            });
        }

        private List<QuarryOutput> loadQuarry(ResourceManager manager) {
            Map<Identifier, List<QuarryOutput>> groups = new LinkedHashMap<>();
            var groupCodec = QuarryOutput.CODEC.listOf(0, 256).fieldOf("outputs").codec();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "quarry/outputs"), makeConditionalOps(), groupCodec, groups);
            Map<Item, QuarryOutput> outputs = new LinkedHashMap<>();
            var ordered = new ArrayList<Identifier>(groups.keySet());
            ordered.sort(java.util.Comparator.comparing((Identifier id) -> !id.equals(DEFAULT_QUARRY)).thenComparing(id -> id));
            for (var id : ordered) {
                for (var output : groups.get(id)) {
                    if (outputs.putIfAbsent(output.item(), output) != null) {
                        LogUtils.getLogger().error("Skipping duplicate Quarry output {} in {}.", BuiltInRegistries.ITEM.getKey(output.item()), id);
                    }
                }
            }
            return List.copyOf(outputs.values());
        }

        @Override
        protected void apply(MineCatalog catalog, ResourceManager manager, ProfilerFiller profiler) {
            this.catalog = catalog;
        }
    }

    public record Source(Item output, Optional<Item> machine) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
        private static final StreamCodec<RegistryFriendlyByteBuf, Source> CODEC = StreamCodec.composite(
                ITEM, Source::output, ByteBufCodecs.optional(ITEM), Source::machine, Source::new);
    }

    public record Sync(List<Source> sources, List<Planting> plantings, List<Item> quarryOutputs) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ClockworkColonies.id("mine_catalog"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(
                Source.CODEC.apply(ByteBufCodecs.list()), Sync::sources,
                ByteBufCodecs.fromCodec(Planting.CODEC).apply(ByteBufCodecs.list()), Sync::plantings,
                Source.ITEM.apply(ByteBufCodecs.list()), Sync::quarryOutputs,
                Sync::new);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    public static final class ClientSources {
        private static Sync catalog = new Sync(List.of(), List.of(), List.of());
        private static Map<Item, List<Item>> machines = Map.of();
        private static Map<Item, Planting> plants = Map.of();

        private ClientSources() {
        }

        public static void update(Sync sync) {
            catalog = sync;
            Map<Item, List<Item>> outputs = new LinkedHashMap<>();
            for (var source : sync.sources()) {
                source.machine().ifPresent(machine -> outputs.computeIfAbsent(machine, ignored -> new ArrayList<>()).add(source.output()));
            }
            machines = Map.copyOf(outputs);
            var byInput = new LinkedHashMap<Item, Planting>();
            sync.plantings().forEach(planting -> byInput.put(planting.input(), planting));
            plants = Map.copyOf(byInput);
        }

        public static List<Source> sources() { return catalog.sources(); }

        public static List<Item> quarryOutputs() { return catalog.quarryOutputs(); }

        public static List<Planting> plantings() { return catalog.plantings(); }

        public static @Nullable Planting planting(FacilityKind kind, Item item) {
            return findPlanting(plants, kind, item);
        }

        public static boolean accepts(Item item) { return machines.containsKey(item); }

        public static List<Item> outputs(Item item) { return machines.getOrDefault(item, List.of()); }
    }
}
