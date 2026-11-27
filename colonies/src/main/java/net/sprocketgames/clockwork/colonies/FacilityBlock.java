package net.sprocketgames.clockwork.colonies;

import net.sprocketgames.clockwork.core.WorkplaceUpgradeKit;

import static net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED;

import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.sprocketgames.clockwork.core.building.AdminBuildingLevel;
import net.sprocketgames.clockwork.core.building.BuildingUpgradeEffects;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.building.MiniatureOutline;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class FacilityBlock extends SupportedBuilding implements EntityBlock, MiniatureOutline, AdminBuildingLevel {
    public static final BooleanProperty COMPACT = BooleanProperty.create("compact");
    public static final IntegerProperty APPEARANCE = IntegerProperty.create("appearance", 1, WorkplaceProgress.MAX_LEVEL);
    private static final IntegerProperty TILE_X = IntegerProperty.create("tile_x", 0, 3);
    private static final IntegerProperty TILE_Z = IntegerProperty.create("tile_z", 0, 3);
    private static final MapCodec<FacilityBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StringRepresentable.fromEnum(FacilityKind::values).fieldOf("kind").forGetter(FacilityBlock::kind),
            propertiesCodec()
    ).apply(instance, FacilityBlock::new));
    private final FacilityKind kind;

    FacilityBlock(FacilityKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(TILE_X, 0).setValue(TILE_Z, 0)
                .setValue(COMPACT, false).setValue(RUINED, false).setValue(APPEARANCE, 1));
    }

    public FacilityKind kind() {
        return kind;
    }

    public IntegerProperty tileX() {
        return TILE_X;
    }

    public IntegerProperty tileZ() {
        return TILE_Z;
    }

    @Override
    protected MapCodec<FacilityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TILE_X, TILE_Z, COMPACT, RUINED, APPEARANCE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state, level, pos, kind.growsPlants()).target();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state, level, pos, kind == FacilityKind.LUMBERYARD).collision();
    }

    @Override
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return geometry(state, level, pos, kind == FacilityKind.LUMBERYARD).pathType();
    }

    private MiniatureStructure.Tile geometry(BlockState state, BlockGetter level, BlockPos pos, boolean includePlants) {
        var layout = kind.layout(state.getValue(COMPACT));
        var rotation = kind.rotation(state.getValue(FACING));
        return structure(level, state, pos, includePlants).tile(layout, rotation, state.getValue(TILE_X), state.getValue(TILE_Z));
    }

    @Override
    public Highlight buildingOutline(BlockState state, BlockGetter level, BlockPos pos) {
        var layout = kind.layout(state.getValue(COMPACT));
        var rotation = kind.rotation(state.getValue(FACING));
        var outline = structure(level, state, pos, kind.growsPlants()).outline(layout, rotation);
        return new Highlight(origin(pos, state), outline);
    }

    private MiniatureStructure structure(BlockGetter level, BlockState state, BlockPos pos, boolean includePlants) {
        if (state.getValue(RUINED) && (kind != FacilityKind.LUMBERYARD || !includePlants)) {
            return kind.ruinedStructure();
        }
        if (includePlants) {
            var anchor = origin(pos, state);
            if ((!(level instanceof Level world) || world.hasChunkAt(anchor))
                    && level.getBlockEntity(anchor) instanceof FacilityMarker marker && marker.getBlockState().is(this)) {
                return marker.growingStructure(kind);
            }
        }
        return kind.structure(state.getValue(APPEARANCE));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(TILE_X) == 0 && state.getValue(TILE_Z) == 0 ? new FacilityMarker(pos, state) : null;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof FacilityMarker marker) {
            marker.attach(server, this);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.tick(state, level, pos, random);
        if (level.getBlockEntity(pos) instanceof FacilityMarker marker) {
            marker.expireActivity(level);
            marker.finishAppearanceUpdate(level);
        }
    }

    Iterable<BlockPos> tiles(BlockPos origin, BlockState state) {
        var rotation = kind.rotation(state.getValue(FACING));
        var layout = kind.layout(state.getValue(COMPACT));
        return BlockPos.betweenClosed(origin, origin.offset(layout.footprintWidth(rotation) - 1, 0,
                layout.footprintDepth(rotation) - 1));
    }

    private Iterable<BlockPos> removalTiles(BlockPos origin, BlockState state) {
        // Older Farms occupied 4x4. Packing one also removes its old outer strip.
        return kind == FacilityKind.FARM && !state.getValue(COMPACT)
                ? BlockPos.betweenClosed(origin, origin.offset(3, 0, 3)) : tiles(origin, state);
    }

    @Override
    protected Iterable<BlockPos> plotTiles(BlockPos tile, BlockState state) {
        return tiles(origin(tile, state), state);
    }

    @Override
    public boolean ownsTile(BlockPos origin, BlockPos tile, BlockState state) {
        return state.is(this) && origin(tile, state).equals(origin);
    }

    static BlockPos origin(BlockPos pos, BlockState state) {
        return pos.offset(-state.getValue(TILE_X), 0, -state.getValue(TILE_Z));
    }

    public static @Nullable ColoniesData.Facility find(ServerLevel level, BlockPos tile, BlockState state) {
        if (!(state.getBlock() instanceof FacilityBlock block)) {
            return null;
        }
        BlockPos origin = origin(tile, state);
        if (level.hasChunkAt(origin) && level.getBlockEntity(origin) instanceof FacilityMarker marker && marker.facility() != null) {
            var facility = ColoniesData.get(level).facility(marker.facility());
            if (facility != null && facility.kind() == block.kind && facility.plot() != null
                    && facility.plot().dimension().equals(level.dimension().identifier()) && facility.plot().origin().equals(origin)) {
                return facility;
            }
        }
        return null;
    }

    public static boolean belongsTo(ServerLevel level, Player player, ColoniesData.Facility facility) {
        var town = TownHallData.get(level).forOwner(SettlementOwner.of(player));
        return town != null && town.id().equals(facility.settlement());
    }

    static boolean withinTerritory(ServerLevel level, Player player, ColoniesData.Facility facility) {
        var town = TownHallData.get(level).forOwner(SettlementOwner.of(player));
        return town != null && town.id().equals(facility.settlement())
                && ProducerWork.withinTerritory(level, facility, town);
    }

    static boolean canAccessMenu(ServerLevel level, Player player, BlockPos tile, ColoniesData.Facility facility) {
        return player.level() == level && !player.isSpectator() && withinTerritory(level, player, facility)
                && (facility.kind() != FacilityKind.REPAIR_STATION
                        || ClaimAccess.canEdit(level, player, InteractionHand.MAIN_HAND, tile));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof WorkplaceUpgradeKit upgrade) {
            if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
                return installUpgrade(server, user, state, pos, hand, stack, upgrade);
            }
            return InteractionResult.CONSUME;
        }
        int slot = kind.supplySlot(stack, level instanceof ServerLevel server ? MineCatalog.get(server.getServer()) : null);
        boolean repairSupply = kind == FacilityKind.REPAIR_STATION && RepairStock.isSupply(stack);
        if (slot < 0 && !repairSupply) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
            var facility = find(server, pos, state);
            if (facility == null || !canAccessMenu(server, user, pos, facility) || !ClaimAccess.canEdit(server, user, hand, pos)) {
                return InteractionResult.FAIL;
            }
            var inventory = facility.inventory();
            if (repairSupply) {
                RepairStock.stock(inventory, stack, user);
                RepairStationMenu.open(user, pos, facility);
                return InteractionResult.SUCCESS_SERVER;
            }
            if (slot == 0 && kind.growsPlants() && facility.level() >= 2 && !inventory.getItem(0).isEmpty()) {
                slot = kind.secondPlantingSlot();
            }
            var supplied = inventory.getItem(slot);
            int count = 0;
            if (slot == 0 || kind.isPlantingSlot(slot) || slot == kind.growerToolSlot()) {
                count = supplied.isEmpty() ? 1 : 0;
            } else if (supplied.isEmpty() || ItemStack.isSameItemSameComponents(stack, supplied)) {
                count = Math.min(stack.getCount(), stack.getMaxStackSize() - supplied.getCount());
            }
            if (count > 0) {
                inventory.setItem(slot, stack.copyWithCount(supplied.getCount() + count));
                stack.consume(count, user);
                if (kind.isPlantingSlot(slot)) {
                    GrowerWork.plantingChanged(server, facility);
                }
            }
            WorkplaceMenu.open(user, pos, facility);
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.CONSUME;
    }

    private InteractionResult installUpgrade(ServerLevel level, ServerPlayer player, BlockState state, BlockPos pos,
                                             InteractionHand hand, ItemStack kit, WorkplaceUpgradeKit upgrade) {
        var facility = find(level, pos, state);
        if (facility == null || !withinTerritory(level, player, facility) || !ClaimAccess.canEdit(level, player, hand, pos)) {
            return WorkplaceUpgrades.refuse(player, "no_access");
        }
        var result = WorkplaceUpgrades.install(player, facility, kit, upgrade.targetLevel, MineCatalog.get(level.getServer()).upgrades(kind));
        if (result == InteractionResult.SUCCESS_SERVER) {
            refreshLevel(level, pos, facility, true);
        }
        return result;
    }

    @Override
    public int changeBuildingLevel(ServerPlayer player, BlockPos pos, BlockState state, boolean upgrade)
            throws CommandSyntaxException {
        var level = player.level();
        var facility = find(level, pos, state);
        if (facility == null) {
            throw AdminBuildingLevel.failure("building_unavailable");
        }
        int target = facility.level() + (upgrade ? 1 : -1);
        if (target > WorkplaceProgress.MAX_LEVEL || target < 1) {
            throw AdminBuildingLevel.failure(upgrade ? "building_max_level" : "building_min_level");
        }
        if (!upgrade && kind == FacilityKind.FORGE
                && !facility.inventory().getItem(ForgeCatalog.FIRST_INPUT + target).isEmpty()) {
            throw AdminBuildingLevel.failure("building_empty_forge_input");
        }
        if (!upgrade && facility.inventory() instanceof RepairStock stock && !stock.fitsAtLevel(target)) {
            throw AdminBuildingLevel.failure("building_empty_repair_stock");
        }
        if (!upgrade && kind == FacilityKind.WAREHOUSE) {
            ColoniesData.get(level).releaseHauler(level, facility, target);
        }
        facility.progress().changeLevel(target);
        refreshLevel(level, pos, facility, upgrade);
        return target;
    }

    private void refreshLevel(ServerLevel level, BlockPos pos, ColoniesData.Facility facility, boolean upgrade) {
        var marker = FacilityMarker.at(level, facility);
        if (marker != null) marker.refreshAppearance(level);
        if (facility.inventory() instanceof RepairStock stock) stock.setChanged();
        TownHallAdvancement.recheck(level, facility.settlement());
        if (upgrade) BuildingUpgradeEffects.play(level, buildingOutline(level.getBlockState(pos), level, pos));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
            var facility = find(server, pos, state);
            if (facility == null || !canAccessMenu(server, user, pos, facility)) {
                return InteractionResult.FAIL;
            }
            if (kind == FacilityKind.WAREHOUSE) {
                WarehouseMenu.open(user, pos, facility);
            } else if (kind == FacilityKind.REPAIR_STATION) {
                RepairStationMenu.open(user, pos, facility);
            } else {
                WorkplaceMenu.open(user, pos, facility);
            }
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected boolean supportsFoundation(BlockGetter level, BlockPos below, BlockState foundation) {
        return (kind == FacilityKind.WAREHOUSE && foundation.is(Blocks.HOPPER))
                || super.supportsFoundation(level, below, foundation);
    }

    @Override
    protected void detachUnsupported(ServerLevel level, BlockPos pos, BlockState state) {
        var origin = origin(pos, state);
        if (!level.hasChunkAt(origin)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        var salvage = DiscoverySalvage.table(level.getBlockEntity(origin));
        var facility = find(level, pos, state);
        if (!level.removeBlock(pos, false)) return;
        if (salvage != null) {
            DiscoverySalvage.drop(level, pos, salvage);
        } else if (facility != null && facility.plot() != null) {
            ColoniesData.get(level).detach(level, facility);
            popResource(level, pos, FacilityItem.packed(this, facility));
        }
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack tool,
                                       boolean willHarvest, FluidState fluid) {
        var facility = level instanceof ServerLevel server ? find(server, pos, state) : null;
        var salvage = DiscoverySalvage.table(level.getBlockEntity(origin(pos, state)));
        if (level instanceof ServerLevel server) {
            if (salvage == null && (facility == null || !belongsTo(server, player, facility))) {
                return false;
            }
            var origin = origin(pos, state);
            for (BlockPos tile : removalTiles(origin, state)) {
                if (!server.hasChunkAt(tile) || (ownsTile(origin, tile, server.getBlockState(tile))
                        && !ClaimAccess.canEdit(server, player, InteractionHand.MAIN_HAND, tile))) {
                    return false;
                }
            }
        }
        if (!super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid)) {
            return false;
        }
        if (level instanceof ServerLevel server && salvage != null) {
            if (!player.isCreative()) DiscoverySalvage.drop(server, pos, salvage);
        } else if (level instanceof ServerLevel server && facility != null) {
            ColoniesData.get(server).detach(server, facility);
            popResource(server, pos, FacilityItem.packed(this, facility));
        }
        return true;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        level.getLightEngine().checkBlock(pos);
        BlockPos origin = origin(pos, state);
        for (BlockPos tile : removalTiles(origin, state)) {
            if (level.hasChunkAt(tile)) {
                var part = level.getBlockState(tile);
                if (ownsTile(origin, tile, part)
                        && level.setBlock(tile, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                    level.getLightEngine().checkBlock(tile);
                }
            } else {
                TownHallData.get(level).deferRemoval(level, origin, tile, this);
            }
        }
    }
}
