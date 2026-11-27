package net.sprocketgames.clockwork.core.golem;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import org.jspecify.annotations.Nullable;

public final class ShrinkingMachineBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<ShrinkingMachineBlock> CODEC = simpleCodec(ShrinkingMachineBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final Map<Direction, VoxelShape> OUTLINES =
            Shapes.rotateHorizontal(Block.box(0.65, 0, 1.65, 14.55, 15.6, 15.45));
    private static final Map<Direction, VoxelShape> COLLISIONS =
            Shapes.rotateHorizontal(Block.box(0.625, 0, 1.625, 15.5, 16, 15.5));

    public ShrinkingMachineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<ShrinkingMachineBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISIONS.get(state.getValue(FACING));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            refreshSkylight(server, pos);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        refreshSkylight(level, pos);
    }

    private static void refreshSkylight(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkAt(pos);
        chunk.getSkyLightSources().update(chunk, SectionPos.sectionRelative(pos.getX()), pos.getY(),
                SectionPos.sectionRelative(pos.getZ()));
        level.getLightEngine().checkBlock(pos);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShrinkingMachineData(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || !state.getValue(ACTIVE)
                || type != CoreContent.SHRINKING_MACHINE_DATA.get()) {
            return null;
        }
        return (world, pos, current, entity) -> ((ShrinkingMachineData) entity).advance(server);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ShrinkingMachineData.accepts(stack)) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.CONSUME;
        }
        if (!(player instanceof ServerPlayer user) || user.isSpectator()
                || !ClaimAccess.canEdit(server, user, hand, pos)
                || !(server.getBlockEntity(pos) instanceof ShrinkingMachineData machine)
                || !machine.start(server, user, stack)) {
            return InteractionResult.CONSUME;
        }
        return InteractionResult.SUCCESS_SERVER;
    }
}
