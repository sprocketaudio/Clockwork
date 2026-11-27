package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.minecraft.client.model.object.statue.CopperGolemStatueModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.CopperGolemStatueBlockRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.animal.golem.CopperGolemOxidationLevels;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class MiniatureStatueRenderer implements BlockEntityRenderer<MiniatureStatueData, MiniatureStatueRenderer.State> {
    private final EnumMap<Pose, CopperGolemStatueModel> models;

    MiniatureStatueRenderer(BlockEntityRendererProvider.Context context) {
        models = MiniatureStatueModels.bake(context::bakeLayer);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(MiniatureStatueData statue, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(statue, state, partial, camera, overlay);
        state.finish = statue.finish();
        state.offset = statue.offset();
        state.facing = statue.getBlockState().getValue(CopperGolemStatueBlock.FACING);
        state.pose = statue.getBlockState().getValue(CopperGolemStatueBlock.POSE);
        state.distanceSquared = camera.distanceToSqr(Vec3.atCenterOf(statue.getBlockPos()));
        state.name = state.distanceSquared <= 256 ? statue.name() : null;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(state.offset.x, state.offset.y, state.offset.z);
        pose.mulPose(CopperGolemStatueBlockRenderer.modelTransformation(state.facing));
        float scale = (float) MiniatureGolem.SCALE;
        pose.scale(scale, scale, scale);
        collector.submitModel(models.get(state.pose), Unit.INSTANCE, pose,
                CopperGolemOxidationLevels.getOxidationLevel(state.finish).texture(),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0, state.breakProgress);
        pose.popPose();
        if (state.name != null) {
            collector.submitNameTag(pose, state.offset.add(0.5, 0.40, 0.5), 0, state.name, true,
                    state.lightCoords, state.distanceSquared, camera);
        }
    }

    static final class State extends BlockEntityRenderState {
        Vec3 offset = Vec3.ZERO;
        WeatherState finish;
        Direction facing;
        Pose pose;
        double distanceSquared;
        @Nullable Component name;
    }
}
