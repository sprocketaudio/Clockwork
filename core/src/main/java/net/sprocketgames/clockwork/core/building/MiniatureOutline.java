package net.sprocketgames.clockwork.core.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public interface MiniatureOutline {
    Highlight buildingOutline(BlockState state, BlockGetter level, BlockPos pos);

    record Highlight(BlockPos origin, VoxelShape shape) {
    }
}
