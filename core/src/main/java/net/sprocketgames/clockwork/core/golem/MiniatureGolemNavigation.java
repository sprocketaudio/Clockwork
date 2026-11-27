package net.sprocketgames.clockwork.core.golem;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import org.jspecify.annotations.Nullable;

final class MiniatureGolemNavigation extends GroundPathNavigation {
    private static final double FLOOR_CLEARANCE = CenteredMiniature.SURFACE_CLEARANCE + 0.00001;

    MiniatureGolemNavigation(MiniatureGolem golem, Level level) {
        super(golem, level);
    }

    @Override
    public @Nullable Path createPath(BlockPos pos, int reachRange) {
        if (level.hasChunkAt(pos) && level.getBlockState(pos).getBlock() instanceof SupportedBuilding) {
            // Let the shape-aware evaluator decide whether the requested ground waypoint is usable.
            return createPath(Set.of(pos), reachRange);
        }
        return super.createPath(pos, reachRange);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        nodeEvaluator = new WalkNodeEvaluator() {
            private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();

            @Override
            public PathType getPathType(PathfindingContext context, int x, int y, int z) {
                var support = context.getBlockState(position.set(x, y - 1, z)).getBlock();
                if (support instanceof AbstractChestBlock<?> || support instanceof SupportedBuilding
                        && context.getPathTypeFromState(x, y - 1, z) == PathType.BLOCKED) {
                    // Shelves, chests and miniature roofs do not make usable walking surfaces.
                    return PathType.FENCE;
                }
                if (context.getBlockState(position.set(x, y, z)).getBlock() instanceof SupportedBuilding
                        && context.getPathTypeFromState(x, y, z) == PathType.BLOCKED) {
                    var center = new Vec3(x + 0.5, y, z + 0.5);
                    return crossesStructure(context.level(), mob, center, center) ? PathType.FENCE
                            : checkNeighbourBlocks(context, x, y, z, PathType.WALKABLE);
                }
                return super.getPathType(context, x, y, z);
            }

            @Override
            public int getNeighbors(Node[] neighbors, Node pos) {
                int count = super.getNeighbors(neighbors, pos);
                var from = nodeCenter(pos);
                int accepted = 0;
                for (int i = 0; i < count; i++) {
                    var next = neighbors[i];
                    if (!crossesStructure(currentContext.level(), mob, from, nodeCenter(next))) {
                        neighbors[accepted++] = next;
                    }
                }
                return accepted;
            }
        };
        return new PathFinder(nodeEvaluator, maxVisitedNodes);
    }

    static boolean clearWaypoint(MiniatureGolem worker, BlockPos pos) {
        var level = worker.level();
        var state = level.getBlockState(pos);
        var center = Vec3.atBottomCenterOf(pos);
        return !(level.getBlockState(pos.below()).getBlock() instanceof AbstractChestBlock<?>)
                && (state.isAir() || state.getBlock() instanceof SupportedBuilding && !crossesStructure(level, worker, center, center));
    }

    private static Vec3 nodeCenter(Node node) {
        return new Vec3(node.x + 0.5, node.y, node.z + 0.5);
    }

    private static boolean crossesStructure(BlockGetter level, Mob worker, Vec3 from, Vec3 to) {
        double halfWidth = worker.getBbWidth() / 2.0;
        double height = worker.getBbHeight();
        double minY = Math.min(from.y, to.y);
        // Miniature roofs can extend above their own block. Also inspect the layer below the feet.
        var first = BlockPos.containing(Math.min(from.x, to.x) - halfWidth, minY - 1, Math.min(from.z, to.z) - halfWidth);
        var last = BlockPos.containing(Math.max(from.x, to.x) + halfWidth, Math.max(from.y, to.y) + height,
                Math.max(from.z, to.z) + halfWidth);
        from = from.add(0, FLOOR_CLEARANCE, 0);
        to = to.add(0, FLOOR_CLEARANCE, 0);
        for (var pos : BlockPos.betweenClosed(first, last)) {
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof SupportedBuilding) && !(state.getBlock() instanceof AbstractChestBlock<?>)) continue;
            for (var box : state.getCollisionShape(level, pos).toAabbs()) {
                // Widen the obstacle by the worker's body so the test sweeps the whole golem along the segment.
                var obstacle = box.move(pos).inflate(halfWidth, 0, halfWidth).expandTowards(0, -height, 0);
                if (obstacle.contains(from) || obstacle.contains(to) || obstacle.clip(from, to).isPresent()) return true;
            }
        }
        return false;
    }

    @Override
    protected void followThePath() {
        var path = getPath();
        if (path == null) return;

        int index = path.getNextNodeIndex();
        if (index < path.getNodeCount() - 1) {
            // The normal waypoint tolerance can cut the corner across a low fence even on a legal route.
            var next = path.getEntityPosAtNode(mob, index + 1);
            next = new Vec3(next.x, getGroundY(next), next.z);
            if (crossesStructure(level, mob, mob.position(), next)) {
                doStuckDetection(getTempMobPos());
                return;
            }
            super.followThePath();
            return;
        }
        // Vanilla's last-node tolerance can stop a miniature outside a workplace's arrival radius.
        var target = path.getNextEntityPos(mob);
        var ground = new Vec3(target.x, getGroundY(target), target.z);
        maxDistanceToWaypoint = 0.5F;
        if (ground.distanceToSqr(mob.position()) <= 0.25 && !crossesStructure(level, mob, mob.position(), ground)) {
            path.advance();
        }
        doStuckDetection(getTempMobPos());
    }
}
