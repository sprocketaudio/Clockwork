package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.DecoratedPotRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.state.DecoratedPotRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallMarker;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import org.jspecify.annotations.Nullable;

final class TownHallDecorationRenderer implements BlockEntityRenderer<TownHallMarker, TownHallDecorationRenderer.State> {
    private final DecoratedPotRenderer pots;
    private final BlockPos potSource;

    TownHallDecorationRenderer(BlockEntityRendererProvider.Context context) {
        pots = new DecoratedPotRenderer(context);
        potSource = TownHallPlot.Stage.TOWER.structure().blocks().entrySet().stream()
                .filter(entry -> entry.getValue().is(Blocks.DECORATED_POT)).map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TownHallMarker marker, State state, float partialTicks, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(marker, state, partialTicks, camera, overlay);
        var block = marker.getBlockState();
        var stage = TownHallBlock.stage(block);
        state.position = null;
        if (stage == TownHallPlot.Stage.TOWER) {
            var rotation = TownHallBlock.rotation(block);
            var layout = stage.layout(block.getValue(TownHallBlock.COMPACT));
            double half = CenteredMiniature.SCALE / 2;
            state.position = layout.position(potSource.getX() + 0.5, potSource.getY(), potSource.getZ() + 0.5, rotation)
                    .subtract(half, 0, half);
            var source = stage.structure().blocks().get(potSource);
            state.pot.direction = rotation.rotate(source.getValue(BlockStateProperties.HORIZONTAL_FACING));
            state.pot.lightCoords = state.lightCoords;
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        var pos = state.position;
        if (pos != null) {
            pose.pushPose();
            pose.translate(pos.x, pos.y, pos.z);
            float scale = (float) CenteredMiniature.SCALE;
            pose.scale(scale, scale, scale);
            pots.submit(state.pot, pose, collector, camera);
            pose.popPose();
        }
    }

    @Override
    public AABB getRenderBoundingBox(TownHallMarker marker) {
        var state = marker.getBlockState();
        var layout = TownHallBlock.stage(state).layout(state.getValue(TownHallBlock.COMPACT));
        var rotation = TownHallBlock.rotation(state);
        var pos = marker.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + layout.footprintWidth(rotation), pos.getY() + 2,
                pos.getZ() + layout.footprintDepth(rotation));
    }

    static final class State extends BlockEntityRenderState {
        private final DecoratedPotRenderState pot = new DecoratedPotRenderState();
        private @Nullable Vec3 position;
    }
}
