package net.sprocketgames.clockwork.core.trail;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import org.jspecify.annotations.Nullable;

public final class TrailSurface {
    private TrailSurface() {}

    public static float snowHeight(BlockState cover) {
        return cover.is(Blocks.SNOW) ? cover.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) / 8.0F : 0;
    }

    public static float miniatureFloorHeight(BlockState cover) {
        return cover.getBlock() instanceof SupportedBuilding ? (float) CenteredMiniature.SURFACE_CLEARANCE : 0;
    }

    public static @Nullable Block material(BlockState ground) {
        if (ground.is(Blocks.SNOW_BLOCK)) return Blocks.SNOW_BLOCK;
        if (ground.is(Blocks.RED_SAND)) return Blocks.SAND;
        if (ground.is(BlockTags.SAND)) return Blocks.RED_SAND;
        if (ground.is(BlockTags.BASE_STONE_OVERWORLD)) return Blocks.GRAVEL;
        if (ground.is(Blocks.GRAVEL)) return Blocks.ANDESITE;
        if (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.PODZOL) || ground.is(Blocks.MYCELIUM) || ground.is(BlockTags.DIRT)) return Blocks.DIRT;
        return null;
    }
}
