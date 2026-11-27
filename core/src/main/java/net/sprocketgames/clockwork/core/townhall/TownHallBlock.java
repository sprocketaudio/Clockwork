package net.sprocketgames.clockwork.core.townhall;

import static net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED;

import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.advancement.ColonyEventTrigger;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.sprocketgames.clockwork.core.building.AdminBuildingLevel;
import net.sprocketgames.clockwork.core.building.BuildingUpgradeEffects;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.building.MiniatureOutline;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class TownHallBlock extends SupportedBuilding implements EntityBlock, MiniatureOutline, AdminBuildingLevel {
    private static final MapCodec<TownHallBlock> CODEC = simpleCodec(TownHallBlock::new);
    public static final IntegerProperty TILE_X = IntegerProperty.create("tile_x", 0, TownHallPlot.footprint(false) - 1);
    public static final IntegerProperty TILE_Z = IntegerProperty.create("tile_z", 0, TownHallPlot.footprint(false) - 1);
    public static final BooleanProperty COMPACT = BooleanProperty.create("compact");
    public static final BooleanProperty EXPANDED = BooleanProperty.create("expanded");
    public static final BooleanProperty TOWER = BooleanProperty.create("tower");
    private static final TagKey<Item> LEVEL_TWO_COST = upgradeCost("town_hall_upgrade_level_2");
    private static final TagKey<Item> LEVEL_THREE_COST = upgradeCost("town_hall_upgrade_level_3");

    private static TagKey<Item> upgradeCost(String path) {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, path));
    }

    public TownHallBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.WEST).setValue(TILE_X, 0).setValue(TILE_Z, 0)
                .setValue(EXPANDED, false).setValue(TOWER, false).setValue(COMPACT, false).setValue(RUINED, false));
    }

    @Override
    protected MapCodec<TownHallBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, TILE_X, TILE_Z, EXPANDED, TOWER, COMPACT, RUINED);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(TILE_X) == 0 && state.getValue(TILE_Z) == 0 ? new TownHallMarker(pos, state) : null;
    }

    public static BlockPos origin(BlockPos pos, BlockState state) {
        return pos.offset(-state.getValue(TILE_X), 0, -state.getValue(TILE_Z));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state).target();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return geometry(state).collision();
    }

    @Override
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return geometry(state).pathType();
    }

    private static MiniatureStructure.Tile geometry(BlockState state) {
        var stage = stage(state);
        return structure(state, stage).tile(stage.layout(state.getValue(COMPACT)), rotation(state), state.getValue(TILE_X), state.getValue(TILE_Z));
    }

    @Override
    public Highlight buildingOutline(BlockState state, BlockGetter level, BlockPos pos) {
        var stage = stage(state);
        return new Highlight(origin(pos, state), structure(state, stage).outline(stage.layout(state.getValue(COMPACT)), rotation(state)));
    }

    private static MiniatureStructure structure(BlockState state, TownHallPlot.Stage stage) {
        return state.getValue(RUINED) ? stage.ruinedStructure() : stage.structure();
    }

    public static TownHallPlot.Stage stage(BlockState state) {
        if (state.getValue(TOWER)) {
            return TownHallPlot.Stage.TOWER;
        }
        return state.getValue(EXPANDED) ? TownHallPlot.Stage.HALL : TownHallPlot.Stage.BELL;
    }

    public static BlockState forStage(BlockState state, TownHallPlot.Stage stage) {
        return state.setValue(EXPANDED, stage != TownHallPlot.Stage.BELL).setValue(TOWER, stage == TownHallPlot.Stage.TOWER);
    }

    public static Rotation rotation(BlockState state) {
        return CenteredMiniature.rotation(stage(state).sourceFacing, state.getValue(FACING));
    }

    public static Iterable<BlockPos> tiles(BlockPos origin, BlockState state) {
        var layout = stage(state).layout(state.getValue(COMPACT));
        var rotation = rotation(state);
        return BlockPos.betweenClosed(origin, origin.offset(layout.footprintWidth(rotation) - 1, 0, layout.footprintDepth(rotation) - 1));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof TownHallMarker marker && marker.owner() != null) {
            var founder = marker.takePlacingPlayer();
            if (TownHallData.get(server).found(server, pos, marker.owner(), state.getValue(COMPACT), stage(state).level) && founder != null) {
                var user = server.getServer().getPlayerList().getPlayer(founder);
                if (user != null) {
                    ColonyEventTrigger.fire(user, ColonyEventTrigger.FOUNDED);
                }
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
            BlockPos origin = origin(pos, state);
            var data = TownHallData.get(server);
            var settlement = data.at(server, origin);
            if (settlement != null) {
                if (settlement.level() == TownHallData.MAX_LEVEL && !state.getValue(TOWER)
                        && settlement.owner().equals(SettlementOwner.of(player))) {
                    tryTower(server, serverPlayer, InteractionHand.MAIN_HAND, origin, state);
                }
                int inset = (TownHallPlot.footprint(settlement.compact()) - 1) / 2;
                var center = origin.offset(inset, 0, inset);
                server.playSound(null, center, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.0F, 1.0F);
                var residents = GolemRecords.get(server);
                var checklist = TownHallAdvancement.evaluate(server, settlement);
                DetailsMenu.openTownHall(serverPlayer, getName(),
                        List.of(Component.translatable("clockwork_core.town_hall.level", settlement.level()),
                                Component.translatable("clockwork_core.town_hall.territory", settlement.territory()),
                                Component.translatable("clockwork_core.town_hall.workers", residents.admittedCount(settlement.id()), settlement.workerCapacity())),
                        viewer -> viewer.level() == server && viewer.isWithinBlockInteractionRange(pos, 0)
                                && server.hasChunkAt(origin) && sameHall(data.at(server, origin), settlement),
                        origin, settlement.level() == TownHallData.MAX_LEVEL,
                        checklist.requirements().stream().map(TownHallAdvancement.Requirement::label).toList(),
                        () -> data.checklist(settlement.id()).display(),
                        !player.isSpectator() && settlement.owner().equals(SettlementOwner.of(player))
                                ? java.util.Optional.of(GolemRoster.snapshot(server, settlement.id())) : java.util.Optional.empty());
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean sameHall(TownHallData.@Nullable Settlement current, TownHallData.Settlement original) {
        return current != null && current.id().equals(original.id()) && current.level() == original.level();
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(LEVEL_TWO_COST) && !stack.is(LEVEL_THREE_COST)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer user)) {
            return InteractionResult.SUCCESS;
        }
        var data = TownHallData.get(server);
        var settlement = data.at(server, origin(pos, state));
        if (settlement == null || !settlement.owner().equals(SettlementOwner.of(user))
                || !ClaimAccess.canEdit(server, user, hand, pos)) {
            return InteractionResult.SUCCESS_SERVER;
        }
        var hallOrigin = settlement.location().origin();
        if (settlement.level() >= TownHallData.MAX_LEVEL) {
            if (!state.getValue(TOWER) && stack.is(LEVEL_THREE_COST) && !tryTower(server, user, hand, hallOrigin, state)) {
                showTowerSpaceRequired(user);
            }
            return InteractionResult.SUCCESS_SERVER;
        }
        if (!stack.is(settlement.level() == 1 ? LEVEL_TWO_COST : LEVEL_THREE_COST)) {
            return InteractionResult.SUCCESS_SERVER;
        }
        var status = TownHallAdvancement.evaluate(server, settlement);
        if (status.requirements().isEmpty()) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!status.ready()) {
            StatusMessage.show(user, Component.translatable("clockwork_core.town_hall.not_ready"));
            return InteractionResult.SUCCESS_SERVER;
        }
        if (settlement.level() == 2) {
            if (!tryTower(server, user, hand, hallOrigin, state)) {
                showTowerSpaceRequired(user);
                return InteractionResult.SUCCESS_SERVER;
            }
        } else {
            int lastTile = TownHallPlot.footprint(settlement.compact()) - 1;
            if (!server.hasChunksAt(hallOrigin, hallOrigin.offset(lastTile, 0, lastTile))) {
                return InteractionResult.SUCCESS_SERVER;
            }
            applyStage(server, hallOrigin, state, TownHallPlot.Stage.HALL);
        }
        var upgraded = updateLevel(server, data, settlement, settlement.level() + 1);
        stack.consume(1, user);
        if (upgraded.level() == TownHallData.MAX_LEVEL) {
            ColonyEventTrigger.creditColony(server, upgraded.id(), member ->
                    ColonyEventTrigger.fire(member, ColonyEventTrigger.TOWN_HALL_MAXIMIZED));
        }
        StatusMessage.show(user, Component.translatable("clockwork_core.town_hall.upgraded", upgraded.level()));
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public int changeBuildingLevel(ServerPlayer player, BlockPos pos, BlockState state, boolean upgrade)
            throws CommandSyntaxException {
        var level = player.level();
        var hallOrigin = origin(pos, state);
        var data = TownHallData.get(level);
        var settlement = data.at(level, hallOrigin);
        if (settlement == null || !level.hasChunkAt(hallOrigin)) {
            throw AdminBuildingLevel.failure("building_unavailable");
        }
        int target = settlement.level() + (upgrade ? 1 : -1);
        if (target > TownHallData.MAX_LEVEL || target < 1) {
            throw AdminBuildingLevel.failure(upgrade ? "building_max_level" : "building_min_level");
        }
        if (!upgrade && GolemRecords.get(level).admittedCount(settlement.id()) > TownHallPlot.WORKER_CAPACITY * target) {
            throw AdminBuildingLevel.failure("building_too_many_golems");
        }
        var next = switch (target) {
            case 1 -> TownHallPlot.Stage.BELL;
            case 2 -> TownHallPlot.Stage.HALL;
            default -> TownHallPlot.Stage.TOWER;
        };
        for (var tile : tiles(hallOrigin, state)) {
            if (!level.hasChunkAt(tile)) throw AdminBuildingLevel.failure("building_needs_space");
        }
        if (next == TownHallPlot.Stage.TOWER) {
            if (!tryTower(level, player, InteractionHand.MAIN_HAND, hallOrigin, state)) {
                throw AdminBuildingLevel.failure("building_needs_space");
            }
        } else {
            applyStage(level, hallOrigin, state, next);
        }
        return updateLevel(level, data, settlement, target).level();
    }

    private TownHallData.Settlement updateLevel(ServerLevel level, TownHallData data,
                                               TownHallData.Settlement settlement, int target) {
        var updated = data.changeLevel(level, settlement, target);
        GolemRecords.get(level).reconcileCapacity(level, updated.id(), updated.workerCapacity());
        if (target > settlement.level()) {
            var origin = updated.location().origin();
            BuildingUpgradeEffects.play(level, buildingOutline(level.getBlockState(origin), level, origin));
        }
        return updated;
    }

    private void applyStage(ServerLevel level, BlockPos origin, BlockState current, TownHallPlot.Stage stage) {
        var next = forStage(current, stage);
        var nextTiles = new java.util.HashSet<BlockPos>();
        for (var tile : tiles(origin, next)) nextTiles.add(tile.immutable());
        for (var tile : tiles(origin, current)) {
            var part = level.getBlockState(tile);
            if (!ownsTile(origin, tile, part)) continue;
            var replacement = nextTiles.contains(tile) ? forStage(part, stage) : Blocks.AIR.defaultBlockState();
            if (level.setBlock(tile, replacement,
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS)) {
                level.getLightEngine().checkBlock(tile);
            }
        }
    }

    private boolean tryTower(ServerLevel level, ServerPlayer player, InteractionHand hand, BlockPos origin, BlockState current) {
        var tower = forStage(current, TownHallPlot.Stage.TOWER);
        var collision = CollisionContext.placementContext(player);
        for (var pos : tiles(origin, tower)) {
            if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos.above()) || !level.getWorldBorder().isWithinBounds(pos)
                    || !ClaimAccess.canEdit(level, player, hand, pos) || !level.isEmptyBlock(pos.above())) {
                return false;
            }
            var state = level.getBlockState(pos);
            if (state.is(this) && origin(pos, state).equals(origin)) {
                continue;
            }
            if (!state.isAir() || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !level.isUnobstructed(towerPart(tower, origin, pos), pos, collision)) {
                return false;
            }
        }
        for (var pos : tiles(origin, tower)) {
            level.setBlock(pos, towerPart(tower, origin, pos), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        return true;
    }

    private static BlockState towerPart(BlockState tower, BlockPos origin, BlockPos pos) {
        return tower.setValue(TILE_X, pos.getX() - origin.getX()).setValue(TILE_Z, pos.getZ() - origin.getZ());
    }

    private static void showTowerSpaceRequired(ServerPlayer player) {
        StatusMessage.error(player, Component.translatable("clockwork_core.town_hall.tower_needs_space"));
    }

    @Override
    protected Iterable<BlockPos> plotTiles(BlockPos tile, BlockState state) {
        return tiles(origin(tile, state), state);
    }

    @Override
    public boolean ownsTile(BlockPos origin, BlockPos tile, BlockState state) {
        return state.is(this) && origin(tile, state).equals(origin);
    }

    @Override
    protected void detachUnsupported(ServerLevel level, BlockPos pos, BlockState state) {
        var origin = origin(pos, state);
        if (!level.hasChunkAt(origin)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        var salvage = DiscoverySalvage.table(level.getBlockEntity(origin));
        var settlement = TownHallData.get(level).at(level, origin);
        if (!level.removeBlock(pos, false)) return;
        if (salvage != null) DiscoverySalvage.drop(level, pos, salvage);
        else if (settlement != null) popResource(level, pos, TownHallItem.packed(settlement.level()));
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack tool,
                                       boolean willHarvest, FluidState fluid) {
        var settlement = level instanceof ServerLevel server ? TownHallData.get(server).at(server, origin(pos, state)) : null;
        if (settlement != null && !settlement.owner().equals(SettlementOwner.of(player))) return false;
        var salvage = DiscoverySalvage.table(level.getBlockEntity(origin(pos, state)));
        if (!super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid)) return false;
        if (level instanceof ServerLevel server && !player.isCreative() && willHarvest) {
            if (salvage != null) DiscoverySalvage.drop(server, pos, salvage);
            else if (settlement != null) popResource(server, pos, TownHallItem.packed(settlement.level()));
        }
        return true;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        clearPlot(level, pos, state);
    }

    void clearPlot(ServerLevel level, BlockPos pos, BlockState state) {
        level.getLightEngine().checkBlock(pos);
        BlockPos origin = origin(pos, state);
        var data = TownHallData.get(level);
        data.remove(level, origin);
        for (BlockPos tile : tiles(origin, state)) {
            if (level.hasChunkAt(tile)) {
                BlockState part = level.getBlockState(tile);
                if (part.is(this) && origin(tile, part).equals(origin)
                        && level.setBlock(tile, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS)) {
                    level.getLightEngine().checkBlock(tile);
                }
            } else {
                data.deferRemoval(level, origin, tile, this);
            }
        }
    }

}
