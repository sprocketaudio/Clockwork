package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.trail.GolemTrails;

public final class DiscoveryFeature extends Feature<DiscoveryConfig> {
    private static final DeferredRegister<net.neoforged.neoforge.attachment.AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ClockworkColonies.MOD_ID);
    private static final java.util.function.Supplier<net.neoforged.neoforge.attachment.AttachmentType<String>> DISCOVERED =
            ATTACHMENTS.register("discovered_site", () -> net.neoforged.neoforge.attachment.AttachmentType.builder(() -> "")
                    .serialize(com.mojang.serialization.Codec.STRING.fieldOf("variant")).build());
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, ClockworkColonies.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ClockworkColonies.MOD_ID);
    public static final java.util.function.Supplier<Feature<DiscoveryConfig>> SITES =
            FEATURES.register("miniature_settlement", DiscoveryFeature::new);
    public static final java.util.function.Supplier<EntityType<DiscoveryResident>> RESIDENT =
            ENTITIES.register("settlement_resident", id -> EntityType.Builder.of(DiscoveryResident::new, MobCategory.MISC)
                    .sized(EntityType.COPPER_GOLEM.getDimensions().width(), EntityType.COPPER_GOLEM.getDimensions().height())
                    .eyeHeight(EntityType.COPPER_GOLEM.getDimensions().eyeHeight()).clientTrackingRange(6)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));
    private static final List<String> NAMES = List.of("Tumble", "Rivet", "Wicket", "Cobble", "Pip", "Brass", "Thistle", "Cogsworth");
    private DiscoveryFeature() { super(DiscoveryConfig.CODEC); }

    static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        FEATURES.register(bus);
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(RESIDENT.get(), CopperGolem.createAttributes().build()));
    }

    @Override
    public boolean place(FeaturePlaceContext<DiscoveryConfig> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.OVERWORLD)) return false;
        var chunk = world.getChunk(context.origin());
        if (chunk.hasData(DISCOVERED) || chunk.hasAnyStructureReferences() || !chunk.getBlockEntitiesPos().isEmpty()) return false;
        var random = context.random();
        var config = context.config();
        var ground = new DiscoveryGround(world, chunk.getPos());
        int count = roll(config.buildings(), random);
        boolean hall = random.nextFloat() < config.hallChance();
        int tier = 1 + random.nextInt(config.maxHallLevel());
        for (int attempt = 0; attempt < 4; attempt++) {
            if (tryLayout(context, ground, count, hall, tier)) return true;
            ground.resetPlots();
        }
        return false;
    }

    private boolean tryLayout(FeaturePlaceContext<DiscoveryConfig> context, DiscoveryGround ground,
                              int count, boolean hall, int tier) {
        var world = context.level();
        var random = context.random();
        var config = context.config();
        var plots = new ArrayList<DiscoveryPlot>();
        var meeting = ground.meetingPoint(random);
        if (meeting == null) return false;
        var firstFacing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        var alongLane = firstFacing.getClockWise();
        // A few buildings can be one tier below the site without mixing Levels 1 and 3.
        int neighbour = Math.max(1, tier - 1);
        for (int i = 0; i < count; i++) {
            var kind = pick(config.pool(), random);
            var facing = i % 2 == 0 ? firstFacing : firstFacing.getOpposite();
            int workplaceLevel = config.active() ? (random.nextInt(4) == 0 ? neighbour : tier) : 1;
            var shape = hall && i == 0 ? DiscoveryPlot.hall(BlockPos.ZERO, tier, facing)
                    : DiscoveryPlot.workplace(BlockPos.ZERO, kind, facing, workplaceLevel);
            boolean placed = false;
            for (int attempt = 0; attempt < 80 && !placed; attempt++) {
                int frontage = i < 2 ? 1 : 6;
                var door = meeting.relative(alongLane, random.nextIntBetweenInclusive(-frontage, frontage))
                        .relative(facing.getOpposite(), 1 + random.nextInt(2));
                var corner = door.subtract(shape.entrance());
                var pos = ground.surface(corner.getX(), corner.getZ());
                if (pos == null || pos.getY() != meeting.getY()) continue;
                var plot = new DiscoveryPlot(pos, shape.state(), shape.width(), shape.depth(), shape.tileX(), shape.tileZ());
                if (ground.reserve(plot, config.clearance())) {
                    plots.add(plot);
                    placed = true;
                }
            }
            if (!placed) return false;
        }

        var routes = new ArrayList<List<BlockPos>>();
        for (int i = 0; i < count; i++) {
            var door = plots.get(i).entrance();
            var path = ground.path(meeting, door);
            if (path.isEmpty() || config.active() && path.size() < 2) return false;
            if (path.size() > 15) return false;
            routes.add(path);
        }
        int population = roll(config.residents(), random);
        var workplaces = new ArrayList<Integer>();
        for (int i = 0; i < count; i++) if (plots.get(i).state().getBlock() instanceof FacilityBlock) workplaces.add(i);
        if (config.active() && workplaces.isEmpty()) return false;
        var statueSpots = new ArrayList<BlockPos>();
        if (!config.active()) {
            var entrances = routes.stream().map(List::getLast).toList();
            for (int n = 0; n < population; n++) {
                var door = entrances.get(n % count);
                var spot = door;
                if (statueSpots.contains(spot)) {
                    spot = null;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        var neighbor = door.relative(side);
                        var candidate = ground.surface(neighbor.getX(), neighbor.getZ());
                        if (candidate != null && !statueSpots.contains(candidate) && ground.path(door, candidate).size() == 2) {
                            spot = candidate;
                            break;
                        }
                    }
                }
                if (spot == null) return false;
                statueSpots.add(spot);
            }
        }
        var chunk = world.getChunk(context.origin());
        chunk.setData(DISCOVERED, config.variant());
        for (var plot : plots) plot.place(world, config);
        var used = new HashSet<java.util.Set<BlockPos>>();
        for (var plot : plots) {
            var door = plot.entrance();
            seedPath(world, door, door.relative(plot.state().getValue(FacilityBlock.FACING).getOpposite()), config.active() ? 14 : 8);
        }
        for (var route : routes) {
            for (int j = 1; j < route.size(); j++) {
                var from = route.get(j - 1);
                var to = route.get(j);
                if (!used.add(java.util.Set.of(from, to))) continue;
                seedPath(world, from, to, config.active() ? 14 : 7);
            }
        }
        if (chunk instanceof net.minecraft.world.level.chunk.LevelChunk live && chunk.hasData(GolemTrails.WEAR)) {
            live.syncData(GolemTrails.WEAR);
        }
        for (int i = 0; i < population; i++) {
            var name = Component.literal(pick(NAMES, random));
            if (config.active()) {
                int station = workplaces.get(i % workplaces.size());
                var worker = RESIDENT.get().create(world.getLevel(), EntitySpawnReason.STRUCTURE);
                if (worker == null) throw new IllegalStateException("Could not create discovery resident");
                worker.setUUID(uuid(random));
                worker.setCustomName(name);
                var route = new ArrayList<BlockPos>();
                if (count > 1) {
                    route.addAll(routes.get((station + 1) % count).reversed());
                    route.removeLast();
                }
                route.addAll(routes.get(station));
                worker.station(plots.get(station).origin(), route, i);
                worker.setWeatherState(WeatherState.values()[random.nextInt(3)]);
                worker.seedRewards(uuid(random), pick(config.traits(), random),
                        config.rewards().roll(random, config.veteranChance(), config.maxXp()));
                world.addFreshEntity(worker);
            } else {
                var pos = statueSpots.get(i);
                DiscoveryGround.prepareTile(world, pos);
                world.setBlock(pos, CoreContent.MINIATURE_STATUE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                var statue = (MiniatureStatueData) world.getBlockEntity(pos);
                var experience = config.rewards().roll(random, config.veteranChance(), config.maxXp());
                statue.seedDiscovery(uuid(random), uuid(random), name, pick(config.traits(), random), experience);
            }
        }
        return true;
    }

    private static void seedPath(WorldGenLevel world, BlockPos from, BlockPos to, int passes) {
        for (int i = 0; i < 8; i++) {
            double t = (i + 0.5) / 8;
            double x = from.getX() + 0.5 + (to.getX() - from.getX()) * t;
            double z = from.getZ() + 0.5 + (to.getZ() - from.getZ()) * t;
            var floor = BlockPos.containing(x, (t < 0.5 ? from : to).getY() - 1, z);
            if (net.sprocketgames.clockwork.core.trail.TrailSurface.material(world.getBlockState(floor)) != null) {
                var chunk = world.getChunk(floor);
                chunk.getData(GolemTrails.WEAR).seed(chunk, floor, x - floor.getX(), z - floor.getZ(), passes);
            }
        }
    }

    private static int roll(InclusiveRange<Integer> range, RandomSource random) {
        return random.nextIntBetweenInclusive(range.minInclusive(), range.maxInclusive());
    }

    private static <T> T pick(List<T> pool, RandomSource random) { return pool.get(random.nextInt(pool.size())); }

    private static UUID uuid(RandomSource random) { return net.minecraft.util.Mth.createInsecureUUID(random); }
}
