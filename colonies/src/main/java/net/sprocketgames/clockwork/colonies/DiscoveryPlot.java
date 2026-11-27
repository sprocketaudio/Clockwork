package net.sprocketgames.clockwork.colonies;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;

record DiscoveryPlot(BlockPos origin, BlockState state, int width, int depth, IntegerProperty tileX, IntegerProperty tileZ) {
    static DiscoveryPlot workplace(BlockPos pos, FacilityKind kind, Direction facing, int level) {
        var block = (FacilityBlock) BuiltInRegistries.BLOCK.getValue(ClockworkColonies.id(kind.getSerializedName()));
        var state = block.defaultBlockState().setValue(FacilityBlock.COMPACT, true)
                .setValue(FacilityBlock.FACING, facing).setValue(FacilityBlock.APPEARANCE, kind.appearanceForLevel(level));
        var rotation = kind.rotation(facing);
        return new DiscoveryPlot(pos, state, kind.layout.footprintWidth(rotation), kind.layout.footprintDepth(rotation),
                block.tileX(), block.tileZ());
    }

    static DiscoveryPlot hall(BlockPos pos, int level, Direction facing) {
        var stage = TownHallPlot.Stage.values()[level - 1];
        var state = TownHallBlock.forStage(CoreContent.TOWN_HALL.get().defaultBlockState()
                .setValue(TownHallBlock.COMPACT, true).setValue(TownHallBlock.FACING, facing), stage);
        var layout = stage.layout(true);
        var rotation = TownHallBlock.rotation(state);
        return new DiscoveryPlot(pos, state, layout.footprintWidth(rotation), layout.footprintDepth(rotation),
                TownHallBlock.TILE_X, TownHallBlock.TILE_Z);
    }

    Iterable<BlockPos> tiles() {
        return BlockPos.betweenClosed(origin, origin.offset(width - 1, 0, depth - 1));
    }

    BlockPos entrance() {
        return switch (state.getValue(FacilityBlock.FACING)) {
            case NORTH -> origin.offset(width / 2, 0, -1);
            case EAST -> origin.offset(width, 0, depth / 2);
            case SOUTH -> origin.offset(width / 2, 0, depth);
            default -> origin.offset(-1, 0, depth / 2);
        };
    }

    void place(WorldGenLevel world, DiscoveryConfig config) {
        for (var pos : tiles()) {
            var tile = state.setValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED, !config.active()).setValue(tileX, pos.getX() - origin.getX()).setValue(tileZ, pos.getZ() - origin.getZ());
            DiscoveryGround.prepareTile(world, pos);
            world.setBlock(pos, tile, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (!pos.equals(origin) && world.getChunk(pos) instanceof net.minecraft.world.level.chunk.ProtoChunk proto) {
                proto.removeBlockEntity(pos);
            }
        }
        var marker = world.getBlockEntity(origin);
        if (marker == null) throw new IllegalStateException("Missing discovery building marker at " + origin);
        var type = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        DiscoverySalvage.mark(marker, ClockworkColonies.id("salvage/" + type));
        marker.getPersistentData().putString("clockwork_discovery_type", config.variant());
        if (marker instanceof FacilityMarker facility) facility.decorateDiscovery(config.active());
    }
}
