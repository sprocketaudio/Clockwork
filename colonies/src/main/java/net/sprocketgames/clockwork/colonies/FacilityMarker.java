package net.sprocketgames.clockwork.colonies;

import java.util.LinkedHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import java.util.UUID;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class FacilityMarker extends BlockEntity {
    private static final int ACTIVITY_LINGER = 8;
    private static final int STORAGE_LANES = 2;
    private @Nullable UUID facility;
    private @Nullable UUID settlement;
    private boolean wildPlanting;
    private Item plantingInput = Items.AIR;
    private Item secondPlantingInput = Items.AIR;
    private @Nullable AnimalData firstAnimal;
    private @Nullable AnimalData secondAnimal;
    private int growth;
    private long activeUntil;
    private boolean active;
    private boolean appearancePending;
    private int openChests;
    private final UUID[] laneOwners = new UUID[STORAGE_LANES];
    private final LinkedHashMap<UUID, Integer> repairLine = new LinkedHashMap<>();
    private final long[] chestUntil = new long[STORAGE_LANES];
    private final long[] chestChangedAt = {-8, -8};

    public FacilityMarker(BlockPos pos, BlockState state) {
        super(ColoniesContent.MARKER.get(), pos, state);
    }

    public @Nullable UUID facility() {
        return facility;
    }

    public Planting.@Nullable Appearance planting(FacilityKind kind) {
        if (wildPlanting) {
            return wildAppearance(kind);
        }
        return clientAppearance(kind, plantingInput);
    }

    public Planting.@Nullable Appearance secondPlanting(FacilityKind kind) {
        return clientAppearance(kind, secondPlantingInput);
    }

    private static Planting.@Nullable Appearance clientAppearance(FacilityKind kind, Item item) {
        return appearance(MineCatalog.ClientSources.planting(kind, item));
    }

    private static Planting.@Nullable Appearance appearance(@Nullable Planting planting) {
        return planting == null ? null : planting.appearance();
    }

    private static Planting.@Nullable Appearance wildAppearance(FacilityKind kind) {
        return switch (kind) {
            case FARM -> Planting.WILD_WHEAT;
            case LUMBERYARD -> Planting.WILD_OAK;
            default -> null;
        };
    }

    public int growth() {
        return growth;
    }

    public @Nullable AnimalData animal(int slot) {
        return slot == HusbandryWork.FIRST_ANIMAL ? firstAnimal : secondAnimal;
    }

    void decorateDiscovery(boolean working) {
        var kind = ((FacilityBlock)getBlockState().getBlock()).kind();
        if (kind.growsPlants()) {
            wildPlanting = true;
            growth = working ? Planting.GROWTH_STEPS : GrowthGeometry.ABANDONED_GROWTH;
        }
        if (working && kind == FacilityKind.HUSBANDRY) {
            firstAnimal = new AnimalData(net.minecraft.resources.Identifier.withDefaultNamespace("chicken"),
                    new CompoundTag(), java.util.Optional.empty());
        }
        setChanged();
    }

    void discoveryActivity(ServerLevel level) {
        activeUntil = level.getGameTime() + ACTIVITY_LINGER;
        if (updateActivity(level.getGameTime())) {
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            level.scheduleTick(worldPosition, state.getBlock(), ACTIVITY_LINGER);
        }
    }

    public boolean active() {
        return active;
    }

    public float chestOpenness(int lane, float partialTick) {
        if (level == null || lane < 0) {
            return 0;
        }
        float progress = Math.clamp((level.getGameTime() - chestChangedAt[lane] + partialTick) / 8, 0, 1);
        return (openChests & (1 << lane)) != 0 ? progress * 0.75F : (1 - progress) * 0.75F;
    }

    static @Nullable FacilityMarker at(ServerLevel level, ColoniesData.Facility facility) {
        var plot = facility.plot();
        return plot != null && level.hasChunkAt(plot.origin())
                && level.getBlockEntity(plot.origin()) instanceof FacilityMarker marker && facility.id().equals(marker.facility)
                ? marker : null;
    }

    boolean reserveLane(ServerLevel level, MiniatureGolem worker, int lane) {
        UUID owner = laneOwners[lane];
        if (owner != null && !owner.equals(worker.getUUID()) && level.getEntity(owner) instanceof MiniatureGolem current
                && current.isAlive()) {
            var visit = ColoniesData.get(level).visit(current);
            if (visit != null && visit.holdsLane(current, facility, lane)) {
                return false;
            }
        }
        laneOwners[lane] = worker.getUUID();
        return true;
    }

    void releaseLane(MiniatureGolem worker, int lane) {
        if (worker.getUUID().equals(laneOwners[lane])) {
            laneOwners[lane] = null;
        }
    }

    boolean waitingForRepair(MiniatureGolem worker) {
        return repairLine.containsKey(worker.getUUID());
    }

    int reserveRepair(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility station) {
        var id = worker.getUUID();
        var data = ColoniesData.get(level);
        boolean changed = false;
        while (!repairLine.isEmpty() && !data.isWaitingForService(level, repairLine.firstEntry().getKey(), station.id())) {
            repairLine.pollFirstEntry();
            changed = true;
        }
        if ((repairLine.isEmpty() || id.equals(repairLine.firstEntry().getKey())) && reserveLane(level, worker, 0)) {
            repairLine.remove(id);
            renumberRepairLine();
            return -1;
        }
        if (changed) {
            renumberRepairLine();
        }
        return repairLine.computeIfAbsent(id, ignored -> repairLine.size());
    }

    private void renumberRepairLine() {
        int position = 0;
        for (var turn : repairLine.entrySet()) {
            turn.setValue(position++);
        }
    }

    static void showActivity(ServerLevel level, ColoniesData.Facility facility, int chestLane) {
        var marker = at(level, facility);
        if (marker != null) {
            long until = level.getGameTime() + ACTIVITY_LINGER;
            marker.activeUntil = until;
            if (chestLane >= 0) {
                marker.chestUntil[chestLane] = until;
            }
            if (marker.updateActivity(level.getGameTime())) {
                sync(level, facility);
                level.scheduleTick(marker.worldPosition, marker.getBlockState().getBlock(), ACTIVITY_LINGER);
            }
            if (facility.kind() == FacilityKind.FORGE && (level.getGameTime() + marker.worldPosition.asLong()) % 8 == 0) {
                marker.showForgeParticles(level, facility.plot());
            }
        }
    }

    private void showForgeParticles(ServerLevel level, ColoniesData.Plot plot) {
        var kind = FacilityKind.FORGE;
        var layout = kind.layout(plot.compact());
        var rotation = kind.rotation(plot.facing());
        var origin = Vec3.atLowerCornerOf(worldPosition);
        // Two flues above the lava and two mouths on the front of the captured blast furnaces.
        for (int column = 4; column <= 5; column++) {
            double x = column + 0.5;
            var chimney = origin.add(layout.position(x, 5.8, 4.5, rotation));
            level.sendParticles(ColoniesContent.FORGE_SMOKE.get(), chimney.x, chimney.y, chimney.z, 0, 0, 0.005, 0, 1);
            var furnace = origin.add(layout.position(x, 1.36, 2.92, rotation));
            level.sendParticles(ColoniesContent.FORGE_FLAME.get(), furnace.x, furnace.y, furnace.z, 1, 0.012, 0.009, 0.012, 0.005);
        }
    }

    void expireActivity(ServerLevel level) {
        long now = level.getGameTime();
        var state = getBlockState();
        if (updateActivity(now)) {
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        if (active) {
            long next = activeUntil;
            for (long expiration : chestUntil) {
                if (expiration > now) {
                    next = Math.min(next, expiration);
                }
            }
            level.scheduleTick(worldPosition, state.getBlock(), (int) (next - now));
        }
    }

    private boolean updateActivity(long now) {
        boolean lit = activeUntil > now;
        int open = 0;
        for (int lane = 0; lane < STORAGE_LANES; lane++) {
            if (chestUntil[lane] > now) {
                open |= 1 << lane;
            }
        }
        boolean changed = lit != active || open != openChests;
        active = lit;
        openChests = open;
        return changed;
    }

    MiniatureStructure growingStructure(FacilityKind kind) {
        int appearance = getBlockState().getValue(FacilityBlock.APPEARANCE);
        if (level instanceof ServerLevel server) {
            var data = ColoniesData.get(server);
            var workplace = facility == null ? null : data.facility(facility);
            if (workplace != null) {
                var catalog = MineCatalog.get(server.getServer());
                return GrowthGeometry.structure(kind, appearance, appearance(GrowerWork.planting(catalog, workplace, 0)),
                        appearance(GrowerWork.planting(catalog, workplace, 1)), data.visibleGrowth(server, workplace));
            }
        }
        return GrowthGeometry.structure(kind, appearance, planting(kind), secondPlanting(kind), growth);
    }

    static void sync(ServerLevel level, ColoniesData.Facility facility) {
        var plot = facility.plot();
        if (plot != null && level.hasChunkAt(plot.origin())) {
            var state = level.getBlockState(plot.origin());
            level.sendBlockUpdated(plot.origin(), state, state, Block.UPDATE_CLIENTS);
        }
    }

    void prepare(UUID settlement, @Nullable UUID facility) {
        this.settlement = settlement;
        this.facility = facility;
        setChanged();
    }

    void attach(ServerLevel level, FacilityBlock block) {
        if (settlement != null) {
            var state = getBlockState();
            var plot = new ColoniesData.Plot(level.dimension().identifier(), getBlockPos(), state.getValue(FacilityBlock.FACING),
                    state.getValue(FacilityBlock.COMPACT));
            var data = ColoniesData.get(level);
            var attached = facility == null ? null : data.facility(facility);
            if (attached != null && plot.equals(attached.plot())) return;
            facility = data.attach(facility, block.kind(), settlement, plot).id();
            setChanged();
            if (block.kind() == FacilityKind.WAREHOUSE) {
                ColonyAchievements.checkFullyOperational(level, settlement);
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && facility != null) {
            appearancePending = true;
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }

    void finishAppearanceUpdate(ServerLevel level) {
        if (appearancePending) refreshAppearance(level);
    }

    void refreshAppearance(ServerLevel level) {
        appearancePending = false;
        if (facility == null || !(getBlockState().getBlock() instanceof FacilityBlock block)) return;
        var workplace = ColoniesData.get(level).facility(facility);
        if (workplace == null || workplace.plot() == null || !workplace.plot().origin().equals(worldPosition)) return;
        var anchor = getBlockState();
        int appearance = block.kind().appearanceForLevel(workplace.progress().level());
        if (anchor.getValue(FacilityBlock.APPEARANCE) == appearance) return;
        var tiles = block.tiles(worldPosition, anchor);
        for (var pos : tiles) {
            if (!level.hasChunkAt(pos)) {
                appearancePending = true;
                level.scheduleTick(worldPosition, block, 40);
                return;
            }
        }
        for (var pos : tiles) {
            var state = level.getBlockState(pos);
            if (block.ownsTile(worldPosition, pos, state)) {
                level.setBlock(pos, state.setValue(FacilityBlock.APPEARANCE, appearance), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (facility == null && wildPlanting) {
            output.putString("planting", getBlockState().getBlock() instanceof FacilityBlock block
                    && block.kind() == FacilityKind.FARM ? "WHEAT" : "OAK");
            output.putInt("visible_growth", growth);
        }
        if (firstAnimal != null && facility == null) output.store("first_animal", AnimalData.CODEC, firstAnimal);
        output.storeNullable("facility", UUIDUtil.CODEC, facility);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        facility = input.read("facility", UUIDUtil.CODEC).orElse(null);
        wildPlanting = input.getString("planting").filter(name -> name.equals("WHEAT") || name.equals("OAK")).isPresent();
        plantingInput = input.read("planting_input", BuiltInRegistries.ITEM.byNameCodec()).orElse(Items.AIR);
        secondPlantingInput = input.read("second_planting_input", BuiltInRegistries.ITEM.byNameCodec()).orElse(Items.AIR);
        growth = input.getIntOr("visible_growth", input.getIntOr("growth", 0));
        firstAnimal = input.read("first_animal", AnimalData.CODEC).orElse(null);
        secondAnimal = input.read("second_animal", AnimalData.CODEC).orElse(null);
        active = input.getBooleanOr("active", false);
        int open = input.getIntOr("open_chests", 0);
        if (open != openChests && level != null && level.isClientSide()) {
            for (int lane = 0; lane < STORAGE_LANES; lane++) {
                if (((open ^ openChests) & (1 << lane)) != 0) {
                    chestChangedAt[lane] = level.getGameTime();
                }
            }
        }
        openChests = open;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (facility == null && wildPlanting) {
            tag.putString("planting", getBlockState().getBlock() instanceof FacilityBlock block
                    && block.kind() == FacilityKind.FARM ? "WHEAT" : "OAK");
        }
        tag.putInt("growth", growth);
        if (firstAnimal != null) tag.store("first_animal", AnimalData.CODEC, firstAnimal);
        tag.putBoolean("active", active);
        tag.putInt("open_chests", openChests);
        if (level instanceof ServerLevel server && facility != null) {
            var data = ColoniesData.get(server);
            var workplace = data.facility(facility);
            if (workplace != null && workplace.kind().growsPlants()) {
                var primary = GrowerWork.plantingInput(workplace, 0);
                var second = GrowerWork.plantingInput(workplace, 1);
                if (primary != Items.AIR) {
                    tag.store("planting_input", BuiltInRegistries.ITEM.byNameCodec(), primary);
                }
                if (second != Items.AIR) {
                    tag.store("second_planting_input", BuiltInRegistries.ITEM.byNameCodec(), second);
                }
                tag.putInt("growth", workplace.growth());
                tag.putInt("visible_growth", data.visibleGrowth(server, workplace));
            } else if (workplace != null && workplace.kind() == FacilityKind.HUSBANDRY) {
                var first = HusbandryWork.animal(workplace, HusbandryWork.FIRST_ANIMAL);
                var second = HusbandryWork.animal(workplace, HusbandryWork.SECOND_ANIMAL);
                if (first != null) {
                    tag.store("first_animal", AnimalData.CODEC, first);
                }
                if (second != null) {
                    tag.store("second_animal", AnimalData.CODEC, second);
                }
            }
        }
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
