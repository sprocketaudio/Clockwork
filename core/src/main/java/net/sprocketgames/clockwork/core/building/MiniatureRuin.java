package net.sprocketgames.clockwork.core.building;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class MiniatureRuin {
    public static final BooleanProperty RUINED = BooleanProperty.create("ruined");
    private MiniatureRuin() {}

    public static Map<BlockPos, BlockState> damaged(Map<BlockPos, BlockState> original) {
        var result = new HashMap<>(original);
        int floor = original.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0);
        var eligible = new HashSet<BlockPos>();
        original.forEach((pos, state) -> {
            if (removable(state) && !state.is(Blocks.LEAF_LITTER)
                    && !(state.getBlock() instanceof net.minecraft.world.level.block.VegetationBlock)
                    && !supportsFixture(original, pos)) eligible.add(pos);
        });
        // Raised walls and roofs take the damage first. Low pens also need breaks in their fences.
        if (eligible.stream().filter(p -> p.getY() > floor).count() >= 16) {
            eligible.removeIf(p -> p.getY() == floor);
        }
        var starts = new ArrayList<BlockPos>();
        var holes = new ArrayList<Set<BlockPos>>();
        int budget = Math.clamp(eligible.size() / 4, 12, 168);
        int sections = eligible.size() >= 140 ? 4 : 3;
        for (int i = 0; i < sections && !eligible.isEmpty(); i++) {
            var start = eligible.stream().filter(p -> java.util.Arrays.stream(Direction.values()).anyMatch(d -> eligible.contains(p.relative(d))))
                    .max(Comparator.<BlockPos>comparingDouble(p -> (p.getY() - floor) * 3 + separation(p, starts))
                            .thenComparingLong(BlockPos::asLong)).orElse(null);
            if (start == null) break;
            starts.add(start);
            var hole = new LinkedHashSet<BlockPos>();
            var queue = new ArrayDeque<BlockPos>();
            queue.add(start);
            int limit = Math.ceilDiv(budget, sections - i);
            while (!queue.isEmpty() && hole.size() < limit) {
                var p = queue.removeFirst();
                if (!eligible.remove(p)) continue;
                result.remove(p);
                hole.add(p);
                for (var direction : Direction.values()) queue.addLast(p.relative(direction));
            }
            holes.add(hole);
            budget -= hole.size();
        }
        for (var hole : holes) {
            var webs = new ArrayList<BlockPos>();
            int count = Math.clamp(hole.size() / 4, 1, 6);
            while (webs.size() < count) {
                var edge = hole.stream().filter(p -> !result.containsKey(p) && touchesStructure(result, p))
                        .max(Comparator.<BlockPos>comparingDouble(p -> separation(p, webs))
                                .thenComparingInt(BlockPos::getY).thenComparingLong(BlockPos::asLong)).orElse(null);
                if (edge == null) break;
                result.put(edge, Blocks.COBWEB.defaultBlockState());
                webs.add(edge);
            }
        }
        return result;
    }

    private static double separation(BlockPos pos, List<BlockPos> others) {
        return others.stream().mapToDouble(pos::distSqr).min().orElse(0);
    }

    private static boolean touchesStructure(Map<BlockPos, BlockState> blocks, BlockPos pos) {
        for (var side : Direction.values()) {
            var neighbor = blocks.get(pos.relative(side));
            if (neighbor != null && !neighbor.is(Blocks.COBWEB)) return true;
        }
        return false;
    }

    private static boolean supportsFixture(Map<BlockPos, BlockState> blocks, BlockPos pos) {
        var above = blocks.get(pos.above());
        var below = blocks.get(pos.below());
        return above != null && !removable(above) || below != null && (below.getBlock() instanceof LanternBlock
                || below.is(Blocks.BELL) && below.getValue(BellBlock.ATTACHMENT) == BellAttachType.CEILING);
    }

    private static boolean removable(BlockState state) {
        return !(state.getBlock() instanceof ChestBlock || state.getBlock() instanceof LanternBlock
                || state.is(Blocks.DECORATED_POT) || state.is(Blocks.BELL) || state.is(Blocks.BLAST_FURNACE) || !state.getFluidState().isEmpty());
    }
}
