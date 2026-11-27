package net.sprocketgames.clockwork.core.townhall;

import com.google.common.base.Suppliers;
import java.util.Map;
import java.util.function.Supplier;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.building.MiniatureRuin;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class TownHallPlot {
    private static final int LEGACY_FOOTPRINT = 4;
    public static final int WORKER_CAPACITY = 4;
    public static final CenteredMiniature APPEARANCE = new CenteredMiniature(9, 9);
    public static final CenteredMiniature LEGACY_APPEARANCE = new CenteredMiniature(9, 9, LEGACY_FOOTPRINT, LEGACY_FOOTPRINT);

    private TownHallPlot() {
    }

    public static int footprint(boolean compact) {
        return compact ? APPEARANCE.footprintWidth() : LEGACY_FOOTPRINT;
    }

    static BlockPos center(BlockPos origin, boolean compact) {
        int inset = footprint(compact) / 2;
        return origin.offset(inset, 0, inset);
    }

    public static Iterable<BlockPos> tiles(BlockPos origin, boolean compact) {
        int lastTile = footprint(compact) - 1;
        return BlockPos.betweenClosed(origin, origin.offset(lastTile, 0, lastTile));
    }

    public enum Stage {
        BELL(1, APPEARANCE, Direction.NORTH, null),
        HALL(2, new CenteredMiniature(12, 14), Direction.NORTH, new Vec3(2.5, 5.5, 1)),
        TOWER(3, new CenteredMiniature(20, 14), Direction.NORTH, new Vec3(9.5, 11, 7.5));

        public final int level;
        public final Direction sourceFacing;
        public final @Nullable Vec3 hangingBell;
        private final CenteredMiniature compact;
        private final CenteredMiniature legacy;
        private final Supplier<MiniatureStructure> structure;
        private final Supplier<MiniatureStructure> ruinedStructure = Suppliers.memoize(this::buildRuinedStructure);

        Stage(int level, CenteredMiniature compact, Direction sourceFacing, @Nullable Vec3 hangingBell) {
            this.level = level;
            this.sourceFacing = sourceFacing;
            this.hangingBell = hangingBell;
            this.compact = compact;
            legacy = new CenteredMiniature(compact.sourceWidth(), compact.sourceDepth(), LEGACY_FOOTPRINT, LEGACY_FOOTPRINT);
            structure = Suppliers.memoize(() -> {
                var captured = MiniatureStructure.read(TownHallPlot.class, "/data/clockwork_core/structure/town_hall/level_" + level + ".nbt");
                return withHangingBell(captured);
            });
        }

        public CenteredMiniature layout(boolean compact) {
            return compact ? this.compact : legacy;
        }

        public MiniatureStructure structure() {
            return structure.get();
        }

        public MiniatureStructure ruinedStructure() {
            return ruinedStructure.get();
        }

        private MiniatureStructure buildRuinedStructure() {
            var original = structure().blocks();
            var damaged = MiniatureRuin.damaged(original);
            if (this == BELL) {
                for (var entry : original.entrySet()) {
                    var post = entry.getKey();
                    if (entry.getValue().is(Blocks.SPRUCE_FENCE)
                            && !damaged.getOrDefault(post, Blocks.AIR.defaultBlockState()).is(Blocks.SPRUCE_FENCE)) {
                        removeUnsupportedEave(damaged, post);
                    }
                }
            }
            damaged.replaceAll((pos, state) -> weatherCopper(state));
            var ruin = new MiniatureStructure(damaged);
            return hasRuinedBell(ruin) ? withHangingBell(ruin) : ruin;
        }

        private static void removeUnsupportedEave(Map<BlockPos, BlockState> damaged, BlockPos post) {
            // Each corner post supports the two-by-two eave and its nearby hanging light.
            for (var pos : BlockPos.betweenClosed(post.offset(-1, 0, -1).atY(5), post.offset(1, 0, 1).atY(6))) {
                var state = damaged.get(pos);
                if (state == null || !state.is(Blocks.SPRUCE_SLAB)) continue;
                damaged.remove(pos);
                var light = damaged.get(pos.below());
                if (light != null && light.getBlock() instanceof net.minecraft.world.level.block.LanternBlock) {
                    damaged.remove(pos.below());
                }
            }
        }

        private MiniatureStructure withHangingBell(MiniatureStructure model) {
            return hangingBell == null ? model : model.withDetail(hangingBell,
                    Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING)
                            .setValue(BellBlock.FACING, sourceFacing));
        }

        public boolean hasRuinedBell() {
            return hasRuinedBell(ruinedStructure());
        }

        private boolean hasRuinedBell(MiniatureStructure model) {
            if (hangingBell == null) return false;
            var low = BlockPos.containing(hangingBell.x, hangingBell.y + 1, hangingBell.z);
            var high = BlockPos.containing(Math.ceil(hangingBell.x), hangingBell.y + 1, Math.ceil(hangingBell.z));
            for (var support : BlockPos.betweenClosed(low, high)) {
                var state = model.blocks().get(support);
                if (state != null && !state.is(Blocks.COBWEB)) return true;
            }
            return false;
        }

        private static BlockState weatherCopper(BlockState state) {
            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (!id.getNamespace().equals("minecraft") || !id.getPath().contains("copper")) {
                return state;
            }
            var path = id.getPath();
            boolean waxed = path.startsWith("waxed_");
            var base = waxed ? path.substring("waxed_".length()) : path;
            if (base.startsWith("weathered_") || base.startsWith("oxidized_")) {
                return state;
            }
            if (base.startsWith("exposed_")) {
                base = base.substring("exposed_".length());
            }
            // The full copper block drops its "_block" suffix after the first oxidation stage.
            var weathered = (waxed ? "waxed_" : "") + "weathered_" + (base.equals("copper_block") ? "copper" : base);
            return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(weathered))
                    .map(block -> block.withPropertiesOf(state)).orElse(state);
        }
    }

    static boolean contains(BlockPos center, BlockPos target, int territory) {
        int half = territory / 2;
        int x = target.getX() - center.getX();
        int z = target.getZ() - center.getZ();
        int upper = territory - half;
        return x >= -half && x < upper && z >= -half && z < upper;
    }

    public static boolean overlapsReservation(BlockPos first, BlockPos second) {
        int reservation = TownHallSettings.territory(TownHallData.MAX_LEVEL);
        return overlapsReservation(first, reservation, second, reservation);
    }

    static boolean overlapsReservation(BlockPos first, int firstSize, BlockPos second, int secondSize) {
        int firstX = first.getX() - firstSize / 2;
        int firstZ = first.getZ() - firstSize / 2;
        int secondX = second.getX() - secondSize / 2;
        int secondZ = second.getZ() - secondSize / 2;
        return firstX < secondX + secondSize && secondX < firstX + firstSize
                && firstZ < secondZ + secondSize && secondZ < firstZ + firstSize;
    }
}
