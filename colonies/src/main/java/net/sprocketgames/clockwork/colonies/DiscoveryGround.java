package net.sprocketgames.clockwork.colonies;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/** All reads and writes stay inside the decorating chunk. No grading or foundations. */
final class DiscoveryGround {
    final ChunkPos chunk;
    private final WorldGenLevel world;
    private final Map<Long, BlockPos> surfaces = new HashMap<>();
    private final Map<Long, BlockPos> bufferedSurfaces = new HashMap<>();
    private final Set<BlockPos> occupied = new HashSet<>();
    private final Set<BlockPos> clearance = new HashSet<>();

    DiscoveryGround(WorldGenLevel world, ChunkPos chunk) {
        this.world = world;
        this.chunk = chunk;
    }

    @Nullable BlockPos surface(int x, int z) {
        if (x <= chunk.getMinBlockX() || x >= chunk.getMaxBlockX()
                || z <= chunk.getMinBlockZ() || z >= chunk.getMaxBlockZ()) return null;
        long key = BlockPos.asLong(x, 0, z);
        if (!bufferedSurfaces.containsKey(key)) {
            var centre = terrain(x, z);
            bufferedSurfaces.put(key, centre != null && hasLevelBorder(centre) ? centre : null);
        }
        return bufferedSurfaces.get(key);
    }

    private boolean hasLevelBorder(BlockPos centre) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var adjacent = terrain(centre.getX() + dx, centre.getZ() + dz);
                if (adjacent == null || adjacent.getY() != centre.getY()) return false;
            }
        }
        return true;
    }

    // Only called for columns inside this chunk, including its outermost ring.
    private @Nullable BlockPos terrain(int x, int z) {
        long key = BlockPos.asLong(x, 0, z);
        if (!surfaces.containsKey(key)) {
            int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            var pos = new BlockPos(x, y, z);
            if (world.getBlockState(pos.below()).is(Blocks.SNOW)) pos = pos.below();
            var soil = world.getBlockState(pos.below());
            boolean natural = net.sprocketgames.clockwork.core.trail.TrailSurface.material(soil) != null
                    && !soil.is(BlockTags.ICE) && !soil.is(Blocks.SUSPICIOUS_SAND);
            surfaces.put(key, natural && clearCover(world.getBlockState(pos)) && soil.getFluidState().isEmpty()
                    && soil.isFaceSturdy(world, pos.below(), Direction.UP) ? pos : null);
        }
        return surfaces.get(key);
    }

    private static boolean clearCover(BlockState cover) {
        if (!cover.getFluidState().isEmpty() || cover.hasBlockEntity()) return false;
        return cover.isAir() || cover.is(Blocks.SNOW) || cover.is(BlockTags.SMALL_FLOWERS)
                || cover.getBlock() instanceof DoublePlantBlock && cover.is(BlockTags.FLOWERS)
                || cover.getBlock() instanceof VegetationBlock && cover.canBeReplaced();
    }

    static void prepareTile(WorldGenLevel world, BlockPos pos) {
        var lower = world.getBlockState(pos);
        if (lower.is(Blocks.SNOW)) {
            var below = pos.below();
            var ground = world.getBlockState(below);
            if (ground.hasProperty(SnowyBlock.SNOWY) && ground.getValue(SnowyBlock.SNOWY)) {
                world.setBlock(below, ground.setValue(SnowyBlock.SNOWY, false),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
            }
        }
        if (lower.getBlock() instanceof DoublePlantBlock && world.getBlockState(pos.above()).is(lower.getBlock())) {
            world.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    @Nullable BlockPos meetingPoint(RandomSource random) {
        for (int attempt = 0; attempt < 9; attempt++) {
            var meeting = surface(chunk.getMinBlockX() + random.nextIntBetweenInclusive(5, 10),
                    chunk.getMinBlockZ() + random.nextIntBetweenInclusive(5, 10));
            if (meeting != null && hasApproach(meeting)) return meeting;
        }
        return null;
    }

    void resetPlots() {
        occupied.clear();
        clearance.clear();
    }

    private boolean hasApproach(BlockPos meeting) {
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(meeting);
        queue.add(meeting);
        while (!queue.isEmpty()) {
            var current = queue.remove();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                var adjacent = current.relative(dir);
                var next = surface(adjacent.getX(), adjacent.getZ());
                if (next == null || next.getY() != meeting.getY() || !seen.add(next)) continue;
                if (seen.size() >= 14) return true;
                queue.add(next);
            }
        }
        return false;
    }

    boolean reserve(DiscoveryPlot plot, int gap) {
        for (var tile : plot.tiles()) {
            if (!tile.equals(surface(tile.getX(), tile.getZ())) || clearance.contains(tile.atY(0))
                    || !clearCover(world.getBlockState(tile.above()))) return false;
        }
        var entrance = plot.entrance();
        var landing = surface(entrance.getX(), entrance.getZ());
        if (!entrance.equals(landing) || occupied.contains(entrance.atY(0))) return false;
        for (var tile : plot.tiles()) {
            occupied.add(tile.atY(0));
            for (var neighbor : BlockPos.betweenClosed(tile.offset(-gap, 0, -gap), tile.offset(gap, 0, gap))) {
                clearance.add(neighbor.atY(0));
            }
        }
        return true;
    }

    List<BlockPos> path(BlockPos from, BlockPos to) {
        var previous = new HashMap<BlockPos, BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(from);
        previous.put(from, from);
        while (!queue.isEmpty()) {
            var current = queue.remove();
            if (current.equals(to)) {
                var route = new ArrayList<BlockPos>();
                for (var step = current; ; step = previous.get(step)) {
                    route.add(step);
                    if (step.equals(from)) break;
                }
                Collections.reverse(route);
                return List.copyOf(route);
            }
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                var adjacent = current.relative(dir);
                var next = surface(adjacent.getX(), adjacent.getZ());
                if (next == null || occupied.contains(next.atY(0)) || next.getY() != from.getY()
                        || previous.containsKey(next)) continue;
                previous.put(next, current);
                queue.add(next);
            }
        }
        return List.of();
    }
}
