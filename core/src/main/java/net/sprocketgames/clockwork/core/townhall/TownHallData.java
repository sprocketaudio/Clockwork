package net.sprocketgames.clockwork.core.townhall;

import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import net.minecraft.core.registries.BuiltInRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;

public final class TownHallData extends SavedData {
    public static final int MAX_LEVEL = 3;
    private static final Codec<TownHallData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Settlement.CODEC.listOf().fieldOf("settlements").forGetter(data -> new ArrayList<>(data.byOwner.values())),
            RemovedTile.CODEC.listOf().optionalFieldOf("removed_tiles", List.of()).forGetter(data ->
                    data.removedByChunk.values().stream().flatMap(List::stream).toList()),
            // The old checklist could earn stability before the current requirements were met.
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.intRange(0, TownHallAdvancement.STABILITY_TICKS))
                    .optionalFieldOf("upgrade_stability_ticks", Map.of()).forGetter(data -> data.stabilityTicks)
    ).apply(instance, TownHallData::new));
    private static final SavedDataType<TownHallData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "town_halls"), TownHallData::new, CODEC);

    private final Map<UUID, Settlement> byOwner = new HashMap<>();
    private final Map<UUID, Settlement> byId = new HashMap<>();
    private final Map<Location, Settlement> byLocation = new HashMap<>();
    private final Map<ChunkKey, List<RemovedTile>> removedByChunk = new HashMap<>();
    private final Map<UUID, Integer> stabilityTicks = new HashMap<>();
    private final Map<UUID, Long> lastQualifiedTick = new HashMap<>();
    private final Map<UUID, TownHallAdvancement.Snapshot> checklists = new HashMap<>();
    private final TownHallFence fence = new TownHallFence();
    private @Nullable SavedDataStorage storage;
    private boolean checkedAdmissions;

    public TownHallData() {
        this(List.of(), List.of(), Map.of());
    }

    private TownHallData(List<Settlement> settlements, List<RemovedTile> removedTiles, Map<UUID, Integer> stability) {
        for (Settlement settlement : settlements) {
            addToIndex(settlement);
            if (settlement.level() < MAX_LEVEL && stability.containsKey(settlement.id())) {
                stabilityTicks.put(settlement.id(), stability.get(settlement.id()));
            }
        }
        for (RemovedTile tile : removedTiles) {
            indexRemoved(tile);
        }
    }

    public static TownHallData get(ServerLevel level) {
        var data = get(level.getServer().getDataStorage());
        if (!data.checkedAdmissions) {
            data.checkedAdmissions = true;
            var records = GolemRecords.get(level);
            for (var settlement : data.byId.values()) {
                records.limitAdmissions(settlement.id(), settlement.workerCapacity());
            }
        }
        return data;
    }

    public static TownHallData get(SavedDataStorage storage) {
        var data = storage.computeIfAbsent(TYPE);
        if (data.storage == null) {
            data.storage = storage;
            for (var settlement : List.copyOf(data.byId.values())) {
                var expansion = TownHallExpansion.get(storage, settlement.id());
                if (!expansion.equals(TownHallExpansion.NONE)) {
                    data.addToIndex(settlement.withExpansion(expansion));
                }
            }
        }
        return data;
    }

    public @Nullable Settlement forOwner(UUID owner) {
        return byOwner.get(owner);
    }

    public @Nullable Settlement settlement(UUID id) {
        return byId.get(id);
    }

    public @Nullable Settlement at(ServerLevel level, BlockPos origin) {
        return byLocation.get(new Location(level.dimension().identifier(), origin));
    }

    public boolean canFound(ServerLevel level, BlockPos origin, UUID owner) {
        return canFound(level, origin, owner, true);
    }

    private boolean canFound(ServerLevel level, BlockPos origin, UUID owner, boolean compact) {
        if (forOwner(owner) != null) {
            return false;
        }
        Identifier dimension = level.dimension().identifier();
        var center = TownHallPlot.center(origin, compact);
        var expansion = expansion(identityForOwner(owner));
        return canReserve(dimension, null, center, TownHallSettings.territory(MAX_LEVEL) + expansion.territory());
    }

    public static int baseTerritory(int hallLevel) {
        return TownHallSettings.territory(hallLevel);
    }

    public boolean canExpand(ServerLevel level, Settlement settlement, int territory) {
        var centre = settlement.center();
        int half = territory / 2;
        int far = territory - half - 1;
        return level.getWorldBorder().isWithinBounds(centre.offset(-half, 0, -half))
                && level.getWorldBorder().isWithinBounds(centre.offset(far, 0, far))
                && canReserve(settlement.location.dimension, settlement.id, centre, territory);
    }

    private boolean canReserve(Identifier dimension, @Nullable UUID excluding, BlockPos center, int size) {
        return byLocation.values().stream().noneMatch(existing -> !existing.id.equals(excluding)
                && existing.location.dimension.equals(dimension) && TownHallPlot.overlapsReservation(
                        existing.center(), existing.reservation(), center, size));
    }

    private TownHallExpansion expansion(UUID colony) {
        return storage == null ? TownHallExpansion.NONE : TownHallExpansion.get(storage, colony);
    }

    public void refreshExpansion(ServerLevel level, UUID colony) {
        var settlement = byId.get(colony);
        if (settlement == null) return;
        var updated = settlement.withExpansion(expansion(colony));
        if (!updated.equals(settlement)) {
            fence.sync(level, addToIndex(updated));
            GolemRecords.get(level).reconcileCapacity(level, colony, updated.workerCapacity());
        }
    }

    boolean found(ServerLevel level, BlockPos origin, UUID owner, boolean compact, int hallLevel) {
        if (!canFound(level, origin, owner, compact)) {
            return false;
        }
        UUID identity = identityForOwner(owner);
        var settlement = new Settlement(identity, owner, new Location(level.dimension().identifier(), origin.immutable()),
                hallLevel, compact, expansion(identity));
        fence.sync(level, addToIndex(settlement));
        GolemRecords.get(level).reconcileCapacity(level, identity, settlement.workerCapacity());
        setDirty();
        return true;
    }

    public static UUID identityForOwner(UUID owner) {
        return UUID.nameUUIDFromBytes((ClockworkCore.MOD_ID + "/settlement/" + owner).getBytes(StandardCharsets.UTF_8));
    }

    public void remove(ServerLevel level, BlockPos origin) {
        var settlement = byLocation.remove(new Location(level.dimension().identifier(), origin));
        if (settlement != null) {
            GolemRecords.get(level).freezeColony(level, settlement.id());
            byOwner.remove(settlement.owner());
            byId.remove(settlement.id());
            stabilityTicks.remove(settlement.id());
            lastQualifiedTick.remove(settlement.id());
            checklists.remove(settlement.id());
            fence.sync(level, fence.replace(settlement, null));
            setDirty();
        }
    }

    Iterable<Settlement> settlements() {
        return byId.values();
    }

    public int stabilityTicks(UUID settlement) {
        return stabilityTicks.getOrDefault(settlement, 0);
    }

    int observeQualification(Settlement settlement, long now, TownHallAdvancement.Qualification qualification) {
        UUID id = settlement.id();
        if (qualification != TownHallAdvancement.Qualification.MET) {
            lastQualifiedTick.remove(id);
            if (qualification == TownHallAdvancement.Qualification.UNLOADED) {
                return stabilityTicks(id);
            }
            if (stabilityTicks.remove(id) != null) {
                setDirty();
            }
            return 0;
        }
        int elapsed = stabilityTicks(id);
        var previous = lastQualifiedTick.put(id, now);
        if (previous != null && now > previous && now - previous <= TownHallAdvancement.CHECK_TICKS) {
            int updated = Math.min(TownHallAdvancement.STABILITY_TICKS, elapsed + (int) (now - previous));
            if (elapsed != updated) {
                stabilityTicks.put(id, updated);
                setDirty();
            }
            return updated;
        }
        return elapsed;
    }

    TownHallAdvancement.Snapshot checklist(UUID settlement) {
        return checklists.getOrDefault(settlement, TownHallAdvancement.Snapshot.EMPTY);
    }

    void setChecklist(UUID settlement, TownHallAdvancement.Snapshot checklist) {
        checklists.put(settlement, checklist);
    }

    Settlement changeLevel(ServerLevel level, Settlement settlement, int target) {
        var updated = new Settlement(settlement.id(), settlement.owner(), settlement.location(), target, settlement.compact(), settlement.expansion());
        fence.sync(level, addToIndex(updated));
        stabilityTicks.remove(settlement.id());
        lastQualifiedTick.remove(settlement.id());
        checklists.remove(settlement.id());
        setDirty();
        return updated;
    }

    public void deferRemoval(ServerLevel level, BlockPos origin, BlockPos tile, Block block) {
        indexRemoved(new RemovedTile(new Location(level.dimension().identifier(), origin), tile.immutable(),
                BuiltInRegistries.BLOCK.getKey(block)));
        setDirty();
    }

    void clearRemovedTiles(ServerLevel level, LevelChunk chunk) {
        List<RemovedTile> removed = removedByChunk.remove(new ChunkKey(level.dimension().identifier(), chunk.getPos().pack()));
        if (removed != null) {
            for (RemovedTile tile : removed) {
                var state = chunk.getBlockState(tile.pos);
                if (state.getBlock() instanceof SupportedBuilding building
                        && BuiltInRegistries.BLOCK.getKey(building).equals(tile.block)
                        && building.ownsTile(tile.plot.origin, tile.pos, state)) {
                    chunk.setBlockState(tile.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
                    level.getLightEngine().checkBlock(tile.pos);
                }
            }
            setDirty();
        }
    }

    private void indexRemoved(RemovedTile tile) {
        var key = new ChunkKey(tile.plot.dimension, ChunkPos.pack(tile.pos));
        var tiles = removedByChunk.computeIfAbsent(key, ignored -> new ArrayList<>());
        if (!tiles.contains(tile)) tiles.add(tile);
    }

    TownHallFence fence() {
        return fence;
    }

    private Set<ChunkPos> addToIndex(Settlement settlement) {
        byOwner.put(settlement.owner, settlement);
        var previous = byId.put(settlement.id, settlement);
        byLocation.put(settlement.location, settlement);
        return fence.replace(previous, settlement);
    }

    public record Location(Identifier dimension, BlockPos origin) {
        private static final Codec<Location> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("dimension").forGetter(Location::dimension),
                BlockPos.CODEC.fieldOf("origin").forGetter(Location::origin)
        ).apply(instance, Location::new));
    }

    public record Settlement(UUID id, UUID owner, Location location, int level, boolean compact, TownHallExpansion expansion) {
        public Settlement(UUID id, UUID owner, Location location, int level, boolean compact) {
            this(id, owner, location, level, compact, TownHallExpansion.NONE);
        }
        private static final Codec<Settlement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Settlement::id),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Settlement::owner),
                Location.CODEC.fieldOf("location").forGetter(Settlement::location),
                Codec.intRange(1, MAX_LEVEL).optionalFieldOf("level", 1).forGetter(Settlement::level),
                Codec.BOOL.optionalFieldOf("compact", false).forGetter(Settlement::compact)
        ).apply(instance, Settlement::new));

        private Settlement withExpansion(TownHallExpansion bounds) {
            return new Settlement(id, owner, location, level, compact, bounds);
        }

        private int reservation() {
            return TownHallSettings.territory(MAX_LEVEL) + expansion.territory();
        }

        public int territory() {
            return TownHallSettings.territory(level) + (level == MAX_LEVEL ? expansion.territory() : 0);
        }

        public int workerCapacity() {
            return TownHallPlot.WORKER_CAPACITY * level + (level == MAX_LEVEL ? expansion.workers() : 0);
        }

        public boolean contains(BlockPos position) {
            return TownHallPlot.contains(center(), position, territory());
        }

        BlockPos center() {
            return TownHallPlot.center(location.origin(), compact);
        }
    }

    private record ChunkKey(Identifier dimension, long chunk) {
    }

    private record RemovedTile(Location plot, BlockPos pos, Identifier block) {
        private static final Codec<RemovedTile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Location.CODEC.fieldOf("plot").forGetter(RemovedTile::plot),
                BlockPos.CODEC.fieldOf("pos").forGetter(RemovedTile::pos),
                Identifier.CODEC.optionalFieldOf("block", CoreContent.TOWN_HALL.getId()).forGetter(RemovedTile::block)
        ).apply(instance, RemovedTile::new));
    }
}
