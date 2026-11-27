package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalMarker;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import org.jspecify.annotations.Nullable;

final class MiniatureAnimalRenderer implements BlockEntityRenderer<MiniatureAnimalMarker, MiniatureAnimalRenderer.State> {
    MiniatureAnimalRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(MiniatureAnimalMarker marker, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(marker, state, partial, camera, overlay);
        var animal = marker.animal();
        state.animal = animal == null ? null : AnimalModel.extract(animal, state.lightCoords,
                marker.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot(), 0, 0);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.animal != null) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            AnimalModel.submit(state.animal, pose, collector, camera, (float) MiniatureGolem.SCALE);
            pose.popPose();
        }
    }

    static final class State extends BlockEntityRenderState {
        @Nullable EntityRenderState animal;
    }
}
