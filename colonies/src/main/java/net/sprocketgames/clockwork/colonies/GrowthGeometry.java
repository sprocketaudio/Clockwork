package net.sprocketgames.clockwork.colonies;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.google.common.cache.CacheBuilder;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import org.jspecify.annotations.Nullable;

public final class GrowthGeometry {
    private static final com.google.common.cache.Cache<Display, MiniatureStructure> GROWN_STRUCTURES =
            CacheBuilder.newBuilder().maximumSize(512).build();

    static final int ABANDONED_GROWTH = 2;
    private static final java.util.function.Supplier<MiniatureStructure> RUINED_FARM =
            com.google.common.base.Suppliers.memoize(() -> {
                var beds = net.sprocketgames.clockwork.core.building.MiniatureRuin.damaged(FacilityKind.FARM.structure().blocks());
                var spots = plantingSpots(beds, Blocks.FARMLAND);
                beds.putAll(blocks(spots, Planting.WILD_WHEAT, ABANDONED_GROWTH, Plot.ALL));
                return new MiniatureStructure(beds);
            });

    public static MiniatureStructure ruinedFarm() {
        return RUINED_FARM.get();
    }

    private GrowthGeometry() {
    }

    public static List<BlockPos> plantingSpots(FacilityKind kind) {
        return plantingSpots(kind, 1);
    }

    public static List<BlockPos> plantingSpots(FacilityKind kind, int appearance) {
        Block soil = kind == FacilityKind.FARM ? Blocks.FARMLAND : Blocks.COARSE_DIRT;
        return plantingSpots(kind.structure(appearance).blocks(), soil);
    }

    private static List<BlockPos> plantingSpots(Map<BlockPos, BlockState> structure, Block soil) {
        return structure.entrySet().stream().filter(entry -> entry.getValue().is(soil))
                .filter(entry -> !structure.containsKey(entry.getKey().above()))
                .map(entry -> entry.getKey().above()).sorted().toList();
    }

    public static int phase(FacilityKind kind, int growth) {
        return kind == FacilityKind.FARM ? growth : Math.min(3, growth / 2);
    }

    public static Map<BlockPos, BlockState> blocks(List<BlockPos> spots, Planting.Appearance planting, int phase, Plot plot) {
        var plants = new HashMap<BlockPos, BlockState>();
        int firstX = spots.stream().mapToInt(BlockPos::getX).min().orElse(0);
        int lastX = spots.stream().mapToInt(BlockPos::getX).max().orElse(0);
        int split = (firstX + lastX) / 2;
        for (int index = 0; index < spots.size(); index++) {
            BlockPos spot = spots.get(index);
            // The Farm template faces north, so east is on the visitor's left.
            boolean first = planting.workplace() == FacilityKind.FARM ? spot.getX() > split : index % 2 == 0;
            if (plot == Plot.ALL || first == (plot == Plot.FIRST)) {
                if (planting.workplace() == FacilityKind.FARM) {
                    addCrop(plants, spots, spot, planting, phase);
                } else {
                    addTree(plants, spot, planting, phase);
                }
            }
        }
        return plants;
    }

    static MiniatureStructure structure(FacilityKind kind, int appearance, Planting.@Nullable Appearance first, Planting.@Nullable Appearance second, int growth) {
        if (first == null && second == null) {
            return kind.structure(appearance);
        }
        var primary = first == null ? second : first;
        var secondary = first == null || first.equals(second) ? null : second;
        var display = new Display(primary, secondary, phase(kind, growth), appearance);
        return GROWN_STRUCTURES.asMap().computeIfAbsent(display, GrowthGeometry::withPlants);
    }

    private static MiniatureStructure withPlants(Display display) {
        var kind = display.primary.workplace();
        var spots = plantingSpots(kind, display.appearance);
        var blocks = new HashMap<>(kind.structure(display.appearance).blocks());
        var secondary = display.secondary;
        blocks.putAll(blocks(spots, display.primary, display.phase, secondary == null ? Plot.ALL : Plot.FIRST));
        if (secondary != null) {
            blocks.putAll(blocks(spots, secondary, display.phase, Plot.SECOND));
        }
        return new MiniatureStructure(blocks);
    }

    private static void addCrop(Map<BlockPos, BlockState> plants, List<BlockPos> spots, BlockPos spot, Planting.Appearance planting, int phase) {
        var plant = planting.plant();
        var seedling = plant.defaultBlockState();
        if (plant == Blocks.MELON_STEM || plant == Blocks.PUMPKIN_STEM) {
            var fruitPos = spot.east();
            if (!spots.contains(spot.west()) && spots.contains(fruitPos)) {
                if (phase == Planting.GROWTH_STEPS) {
                    boolean melon = plant == Blocks.MELON_STEM;
                    var attached = melon ? Blocks.ATTACHED_MELON_STEM : Blocks.ATTACHED_PUMPKIN_STEM;
                    plants.put(spot, attached.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
                    plants.put(fruitPos, (melon ? Blocks.MELON : Blocks.PUMPKIN).defaultBlockState());
                } else {
                    plants.put(spot, seedling.setValue(StemBlock.AGE, age(spot, phase, 7)));
                }
            }
        } else if (plant == Blocks.TORCHFLOWER_CROP) {
            plants.put(spot, phase >= 6 ? Blocks.TORCHFLOWER.defaultBlockState()
                    : seedling.setValue(BlockStateProperties.AGE_1, age(spot, phase, 2) > 0 ? 1 : 0));
        } else if (plant == Blocks.PITCHER_CROP) {
            int age = age(spot, phase, PitcherCropBlock.MAX_AGE);
            var lower = seedling.setValue(PitcherCropBlock.AGE, age);
            plants.put(spot, lower);
            if (age >= 3) {
                plants.put(spot.above(), lower.setValue(PitcherCropBlock.HALF, DoubleBlockHalf.UPPER));
            }
        } else if (plant == Blocks.SUGAR_CANE) {
            int height = 1 + age(spot, phase, 2);
            for (int offset = 0; offset < height; offset++) {
                plants.put(spot.above(offset), seedling);
            }
        } else if (plant instanceof CropBlock crop) {
            plants.put(spot, crop.getStateForAge(age(spot, phase, crop.getMaxAge())));
        } else {
            if (plant.getStateDefinition().getProperty("age") instanceof IntegerProperty age) {
                var values = age.getPossibleValues();
                int first = values.getFirst();
                seedling = seedling.setValue(age, first + age(spot, phase, values.getLast() - first));
            }
            plants.put(spot, seedling);
        }
    }

    private static int age(BlockPos spot, int phase, int max) {
        int delay = (spot.getZ() + spot.getX() / 2) % 3;
        return phase == Planting.GROWTH_STEPS ? max : Mth.clamp((phase - delay) * max / 6, 0, max);
    }

    private static void addTree(Map<BlockPos, BlockState> blocks, BlockPos base, Planting.Appearance planting, int phase) {
        if (phase == 0) {
            blocks.put(base, planting.plant().defaultBlockState());
            return;
        }
        var tree = planting.tree().orElseThrow();
        var log = tree.log().defaultBlockState();
        var leaves = tree.leaves().defaultBlockState();
        int trunk = phase + 1;
        for (int y = 0; y < trunk; y++) {
            blocks.put(base.above(y), log);
        }
        blocks.put(base.above(trunk), leaves);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            blocks.put(base.above(trunk - 1).relative(direction), leaves);
            if (phase == 3) {
                if (tree.log() == Blocks.BIRCH_LOG || tree.log() == Blocks.JUNGLE_LOG) {
                    blocks.put(base.above(trunk).relative(direction), leaves);
                } else if (tree.log() == Blocks.SPRUCE_LOG) {
                    blocks.put(base.above(trunk - 2).relative(direction), leaves);
                    blocks.put(base.above(trunk - 2).relative(direction).relative(direction.getClockWise()), leaves);
                } else {
                    blocks.put(base.above(trunk - 1).relative(direction).relative(direction.getClockWise()), leaves);
                }
            }
        }
    }

    public enum Plot { ALL, FIRST, SECOND }

    private record Display(Planting.Appearance primary, Planting.@Nullable Appearance secondary, int phase, int appearance) {
    }
}
