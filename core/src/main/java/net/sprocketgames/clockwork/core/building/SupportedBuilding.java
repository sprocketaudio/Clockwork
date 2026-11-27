package net.sprocketgames.clockwork.core.building;

import java.util.LinkedHashSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;

public abstract class SupportedBuilding extends HorizontalDirectionalBlock {
    protected SupportedBuilding(Properties properties) { super(properties); }

    public static boolean supported(BlockGetter level, BlockPos tile) {
        var below = tile.below();
        return sturdyTop(level, below, level.getBlockState(below));
    }

    final boolean hasFoundation(BlockGetter level, BlockPos tile) {
        var below = tile.below();
        return supportsFoundation(level, below, level.getBlockState(below));
    }

    protected boolean supportsFoundation(BlockGetter level, BlockPos below, BlockState foundation) {
        return sturdyTop(level, below, foundation);
    }

    private static boolean sturdyTop(BlockGetter level, BlockPos pos, BlockState state) {
        return state.isFaceSturdy(level, pos, Direction.UP);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && !hasFoundation(level, pos)) detachUnsupported(server, pos, state);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighbor, BlockState adjacent, RandomSource random) {
        if (direction == Direction.DOWN && !supportsFoundation(level, neighbor, adjacent)) {
            ticks.scheduleTick(pos, this, 1);
        }
        return state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!hasFoundation(level, pos)) detachUnsupported(level, pos, state);
    }

    protected abstract Iterable<BlockPos> plotTiles(BlockPos tile, BlockState state);

    public final @Nullable BlockPos nearestOpenEdge(BlockPos tile, BlockState state, Predicate<BlockPos> available) {
        var plot = new LinkedHashSet<BlockPos>();
        plotTiles(tile, state).forEach(pos -> plot.add(pos.immutable()));
        BlockPos nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var part : plot) {
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = part.relative(side);
                double nextDistance = next.distSqr(tile);
                if (nextDistance < distance && !plot.contains(next) && available.test(next)) {
                    nearest = next;
                    distance = nextDistance;
                }
            }
        }
        return nearest;
    }

    public abstract boolean ownsTile(BlockPos origin, BlockPos tile, BlockState state);

    protected abstract void detachUnsupported(ServerLevel level, BlockPos pos, BlockState state);
}
