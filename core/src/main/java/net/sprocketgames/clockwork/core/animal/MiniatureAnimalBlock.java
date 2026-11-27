package net.sprocketgames.clockwork.core.animal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;

public final class MiniatureAnimalBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 6, 11);

    public MiniatureAnimalBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() != null
                && !ClaimAccess.canEdit(level, context.getPlayer(), context.getHand(), context.getClickedPos())) {
            return null;
        }
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiniatureAnimalMarker(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack tool,
                                       boolean willHarvest, FluidState fluid) {
        if (level instanceof ServerLevel server && !ClaimAccess.canEdit(server, player, InteractionHand.MAIN_HAND, pos)) {
            return false;
        }
        var old = level.getBlockEntity(pos);
        if (!super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid)) {
            return false;
        }
        if (level instanceof ServerLevel server && old instanceof MiniatureAnimalMarker marker && marker.animal() != null) {
            popResource(server, pos, marker.animal().store(new ItemStack(CoreContent.MINIATURE_ANIMAL_ITEM.get())));
        }
        return true;
    }
}
