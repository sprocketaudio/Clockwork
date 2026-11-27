package net.sprocketgames.clockwork.colonies.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityMarker;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.GrowthGeometry.Plot;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.client.AnimalModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.RabbitRenderState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;

final class WorkplaceRenderer implements BlockEntityRenderer<FacilityMarker, WorkplaceRenderer.State> {
    private static final float PEN_ANIMAL_SCALE = 0.20F;
    private static final int ANIMAL_ROUTE_TICKS = 150;
    private static final int ANIMAL_DRIFT_TICKS = 480;
    private final ChestRenderer<ChestBlockEntity> chestRenderer;

    WorkplaceRenderer(BlockEntityRendererProvider.Context context) {
        chestRenderer = new ChestRenderer<>(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FacilityMarker marker, State state, float partialTicks, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(marker, state, partialTicks, camera, overlay);
        var blockState = marker.getBlockState();
        var kind = ((FacilityBlock) blockState.getBlock()).kind();
        var facing = blockState.getValue(FacilityBlock.FACING);
        int appearance = blockState.getValue(FacilityBlock.APPEARANCE);
        var layout = kind.layout(blockState.getValue(FacilityBlock.COMPACT));
        var rotation = kind.rotation(facing);
        state.offsetX = (layout.footprintWidth(rotation) - kind.layout.footprintWidth(rotation)) * 0.5F;
        state.offsetZ = (layout.footprintDepth(rotation) - kind.layout.footprintDepth(rotation)) * 0.5F;
        state.growthOffset.translation(state.offsetX, 0, state.offsetZ);
        state.parts = WorkplaceModels.chests(kind, appearance, facing);
        state.lamps.clear();
        var lampModel = WorkplaceModels.lamps(kind, appearance, facing, marker.active());
        if (lampModel != null) {
            state.lamps.setupModel(state.growthOffset, false).add(lampModel);
        }
        state.active = marker.active();
        state.animals.clear();
        if (kind == FacilityKind.HUSBANDRY && marker.getLevel() != null) {
            setupAnimals(marker, state, layout, rotation, marker.getLevel().getGameTime(), partialTicks);
        }
        state.chestOpenness[0] = marker.chestOpenness(0, partialTicks);
        state.chestOpenness[1] = marker.chestOpenness(1, partialTicks);
        state.growth.clear();
        if (kind == FacilityKind.FORGE) {
            var furnaces = WorkplaceModels.forgeFurnaces(appearance, facing, state.active);
            if (furnaces != null) {
                state.growth.setupModel(state.growthOffset, false).add(furnaces);
            }
        }
        // Abandoned Farm crops are part of its damaged beds.
        if (kind == FacilityKind.FARM && blockState.getValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED)) return;
        var first = marker.planting(kind);
        var second = marker.secondPlanting(kind);
        if (first == null || second == null || first.equals(second)) {
            var planting = first == null ? second : first;
            if (planting != null && planting.workplace() == kind) {
                var model = GrowthModels.model(planting, facing, marker.growth(), Plot.ALL, appearance);
                if (model != null) {
                    state.growth.setupModel(state.growthOffset, false).add(model);
                }
            }
        } else if (first.workplace() == kind && second.workplace() == kind) {
            var firstModel = GrowthModels.model(first, facing, marker.growth(), Plot.FIRST, appearance);
            var secondModel = GrowthModels.model(second, facing, marker.growth(), Plot.SECOND, appearance);
            var parts = state.growth.setupModel(state.growthOffset, false);
            if (firstModel != null) {
                parts.add(firstModel);
            }
            if (secondModel != null) {
                parts.add(secondModel);
            }
        }
    }

    private static void setupAnimals(FacilityMarker marker, State state, CenteredMiniature layout, Rotation rotation,
                                     long gameTime, float partialTicks) {
        var first = marker.animal(0);
        var second = marker.animal(1);
        if (first == null && second == null) {
            return;
        }
        boolean mixed = first != null && second != null;
        float age = Math.floorMod(gameTime, 2400) + partialTicks;
        float south = rotation.rotate(Direction.SOUTH).toYRot();
        double penCenterX = layout.sourceWidth() / 2.0;
        int count = mixed ? 4 : 3;
        for (int i = 0; i < count; i++) {
            var animal = mixed ? (i % 2 == 0 ? first : second) : (first == null ? second : first);
            double centerX = penCenterX + (i % 2 == 0 ? -3.6 : 3.6);
            double centerZ = i < 2 ? 3.4 : 10.6;
            if (!mixed && i == 2) {
                centerX = penCenterX;
            }
            double stride = (age / ANIMAL_ROUTE_TICKS + (double) i / count) * Math.TAU;
            double drift = (age / ANIMAL_DRIFT_TICKS + i * 0.25) * Math.TAU;
            // The slower offset changes the shape of each route without a jump at the end of a lap.
            double xBend = 2 * stride + drift;
            double zBend = 3 * stride + drift;
            double x = 1.45 * Math.cos(stride) + 0.25 * Math.sin(xBend);
            double z = 1.05 * Math.sin(stride) + 0.20 * Math.sin(zBend);
            double driftRate = (double) ANIMAL_ROUTE_TICKS / ANIMAL_DRIFT_TICKS;
            double dx = -1.45 * Math.sin(stride) + 0.25 * (2 + driftRate) * Math.cos(xBend);
            double dz = 1.05 * Math.cos(stride) + 0.20 * (3 + driftRate) * Math.cos(zBend);
            var point = layout.position(centerX + x, 1, centerZ + z, rotation);
            float animationAge = age + i * 7;
            float facing = south + (float) Math.toDegrees(Math.atan2(-dx, dz));
            var model = AnimalModel.extract(animal, state.lightCoords, facing, animationAge, 0.42F);
            if (model instanceof RabbitRenderState rabbit) {
                int tick = (int) animationAge;
                rabbit.hopAnimationState.start(tick - tick % 14);
            }
            if (model != null) {
                state.animals.add(new AnimalPart(point, model));
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.lamps.isEmpty()) {
            state.lamps.submit(pose, collector, state.active ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords,
                    OverlayTexture.NO_OVERLAY, 0);
        }
        if (!state.growth.isEmpty()) {
            state.growth.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        }
        for (var part : state.animals) {
            pose.pushPose();
            pose.translate(part.position().x, part.position().y, part.position().z);
            AnimalModel.submit(part.model(), pose, collector, camera, PEN_ANIMAL_SCALE);
            pose.popPose();
        }
        if (state.parts.isEmpty()) {
            return;
        }
        var chest = new ChestRenderState();
        chest.lightCoords = state.lightCoords;
        for (var part : state.parts) {
            var pos = part.position();
            chest.facing = part.facing();
            chest.type = part.type();
            chest.material = part.material();
            chest.open = part.storageLane() < 0 ? 0 : state.chestOpenness[part.storageLane()];
            pose.pushPose();
            pose.translate(pos.x + state.offsetX, pos.y, pos.z + state.offsetZ);
            float scale = (float) CenteredMiniature.SCALE;
            pose.scale(scale, scale, scale);
            chestRenderer.submit(chest, pose, collector, camera);
            pose.popPose();
        }
    }

    @Override
    public AABB getRenderBoundingBox(FacilityMarker marker) {
        var state = marker.getBlockState();
        var kind = ((FacilityBlock) state.getBlock()).kind();
        var rotation = kind.rotation(state.getValue(FacilityBlock.FACING));
        var layout = kind.layout(state.getValue(FacilityBlock.COMPACT));
        var pos = marker.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + layout.footprintWidth(rotation), pos.getY() + 2,
                pos.getZ() + layout.footprintDepth(rotation));
    }

    static final class State extends BlockEntityRenderState {
        private List<WorkplaceModels.ChestPart> parts = List.of();
        private final List<AnimalPart> animals = new ArrayList<>(4);
        private final BlockModelRenderState growth = new BlockModelRenderState();
        private final BlockModelRenderState lamps = new BlockModelRenderState();
        private final Matrix4f growthOffset = new Matrix4f();
        private float offsetX;
        private float offsetZ;
        private boolean active;
        private final float[] chestOpenness = new float[2];
    }

    private record AnimalPart(Vec3 position, EntityRenderState model) {}
}
