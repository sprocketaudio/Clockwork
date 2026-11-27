package net.sprocketgames.clockwork.colonies.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.Direction;
import net.sprocketgames.clockwork.colonies.GrowthGeometry;
import net.sprocketgames.clockwork.colonies.GrowthGeometry.Plot;
import net.sprocketgames.clockwork.colonies.Planting;
import net.sprocketgames.clockwork.core.client.CapturedMiniatureModels;

final class GrowthModels {
    private static final Cache<Stage, BlockStateModelPart> BAKED = CacheBuilder.newBuilder().maximumSize(1024).build();

    private GrowthModels() {
    }

    static void invalidate() {
        BAKED.invalidateAll();
    }

    static BlockStateModelPart model(Planting.Appearance planting, Direction facing, int growth, Plot plot, int appearance) {
        int phase = GrowthGeometry.phase(planting.workplace(), growth);
        return BAKED.asMap().computeIfAbsent(new Stage(planting, facing, phase, plot, appearance), GrowthModels::bake);
    }

    private static BlockStateModelPart bake(Stage stage) {
        var kind = stage.planting.workplace();
        var spots = GrowthGeometry.plantingSpots(kind, stage.appearance);
        var plants = GrowthGeometry.blocks(spots, stage.planting, stage.phase, stage.plot);
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        return CapturedMiniatureModels.bakeOverlay(models::get, plants, kind.layout, kind.rotation(stage.facing));
    }

    private record Stage(Planting.Appearance planting, Direction facing, int phase, Plot plot, int appearance) {
    }
}
