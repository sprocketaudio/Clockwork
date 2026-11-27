package net.sprocketgames.clockwork.core.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.object.statue.CopperGolemStatueModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.CopperGolemStatueBlockRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.animal.golem.CopperGolemOxidationLevels;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineBlock;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineData;
import org.jspecify.annotations.Nullable;

final class ShrinkingMachineRenderer implements BlockEntityRenderer<ShrinkingMachineData, ShrinkingMachineRenderer.State> {
    private static final ShrinkingMachineMotion MOTION = ShrinkingMachineMotion.load();
    private static final Map<ShrinkingMachineMotion.Part, StandaloneModelKey<List<BlockStateModelPart>>> PARTS = makeKeys();
    private static final int[] NO_TINT = new int[0];
    private static final Direction SPECIMEN_FACING = Direction.NORTH;


    private final EnumMap<Pose, CopperGolemStatueModel> statues;
    private final EnumMap<Pose, AABB> statueBounds = new EnumMap<>(Pose.class);
    private final Cache<AnimalData, AABB> animalBounds = CacheBuilder.newBuilder().maximumSize(128).build();

    ShrinkingMachineRenderer(BlockEntityRendererProvider.Context context) {
        statues = MiniatureStatueModels.bake(context::bakeLayer);
        for (var entry : statues.entrySet()) {
            var transform = new PoseStack();
            transform.mulPose(CopperGolemStatueBlockRenderer.modelTransformation(SPECIMEN_FACING));
            var bounds = new BoundsProbe();
            bounds.measure(entry.getValue(), Unit.INSTANCE, transform);
            statueBounds.put(entry.getKey(), bounds.result());
        }
    }

    private static Map<ShrinkingMachineMotion.Part, StandaloneModelKey<List<BlockStateModelPart>>> makeKeys() {
        var keys = new LinkedHashMap<ShrinkingMachineMotion.Part, StandaloneModelKey<List<BlockStateModelPart>>>();
        for (var part : MOTION.hardware()) {
            keys.put(part, new StandaloneModelKey<>(part.model()::toString));
        }
        return keys;
    }

    static void registerModels(ModelEvent.RegisterStandalone event) {
        PARTS.forEach((part, key) -> event.register(key, new SimpleUnbakedStandaloneModel<>(part.model(),
                (model, baker, name) -> List.of(SimpleModelWrapper.bake(baker, model, BlockModelRotation.IDENTITY)))));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ShrinkingMachineData machine, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(machine, state, partial, camera, overlay);
        state.active = machine.getBlockState().getValue(ShrinkingMachineBlock.ACTIVE);
        state.facing = machine.getBlockState().getValue(ShrinkingMachineBlock.FACING);
        state.seconds = Mth.clamp(machine.animationTicks(partial), 0, ShrinkingMachineData.CYCLE_TICKS) / 20F;
        state.statue = null;
        state.animal = null;
        state.animalData = null;
        var input = machine.displayInput();
        if (state.active && !input.isEmpty()) {
            if (input.is(CoreContent.CAGE.get())) {
                state.animalData = AnimalData.read(input);
                if (state.animalData != null) {
                    state.animal = AnimalModel.extract(state.animalData, state.lightCoords, 180F, 0, 0);
                }
            } else {
                state.statue = ShrinkingMachineData.statuePose(input);
                state.finish = ShrinkingMachineData.statueFinish(input);
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.active) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(Direction.NORTH.toYRot() - state.facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        var models = Minecraft.getInstance().getModelManager();
        for (var entry : PARTS.entrySet()) {
            var geometry = models.getStandaloneModel(entry.getValue());
            if (geometry != null) {
                pose.pushPose();
                if (entry.getKey().apply(pose, state.seconds)) {
                    collector.submitBlockModel(pose, RenderTypes.cutoutMovingBlock(), geometry, NO_TINT,
                            state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
                }
                pose.popPose();
            }
        }
        if (state.animal != null || state.statue != null) {
            submitSocket(MOTION.input(), state, pose, collector, camera);
            submitSocket(MOTION.output(), state, pose, collector, camera);
        }
        pose.popPose();
    }

    private void submitSocket(ShrinkingMachineMotion.Part socket, State state, PoseStack pose,
                              SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        if (socket.apply(pose, state.seconds)) {
            if (state.animal != null && state.animalData != null) {
                var bounds = animalBounds.getIfPresent(state.animalData);
                if (bounds == null) {
                    var probe = new BoundsProbe();
                    AnimalModel.submit(state.animal, new PoseStack(), probe, camera, 1);
                    bounds = probe.result();
                    animalBounds.put(state.animalData, bounds);
                }
                fit(pose, socket.fit(), bounds);
                AnimalModel.submit(state.animal, pose, collector, camera, 1);
            } else if (state.statue != null) {
                fit(pose, socket.fit(), statueBounds.get(state.statue));
                pose.mulPose(CopperGolemStatueBlockRenderer.modelTransformation(SPECIMEN_FACING));
                collector.submitModel(statues.get(state.statue), Unit.INSTANCE, pose,
                        CopperGolemOxidationLevels.getOxidationLevel(state.finish).texture(),
                        state.lightCoords, OverlayTexture.NO_OVERLAY, 0, null);
            }
        }
        pose.popPose();
    }

    private static void fit(PoseStack pose, float pixels, AABB bounds) {
        double largest = Math.max(bounds.getXsize(), Math.max(bounds.getYsize(), bounds.getZsize()));
        float scale = (float) (pixels / (16 * largest));
        pose.scale(scale, scale, scale);
        Vec3 center = bounds.getCenter();
        pose.translate(-center.x, -bounds.minY, -center.z);
    }

    static final class State extends BlockEntityRenderState {
        boolean active;
        Direction facing = Direction.NORTH;
        float seconds;
        @Nullable Pose statue;
        WeatherState finish = WeatherState.OXIDIZED;
        @Nullable AnimalData animalData;
        @Nullable EntityRenderState animal;
    }

    private static final class BoundsProbe extends SubmitNodeStorage {
        private final AABB.Builder bounds = new AABB.Builder();

        private <S> void measure(Model<? super S> model, S state, PoseStack pose) {
            model.setupAnim(state);
            model.root().getExtentsForGui(pose, bounds::include);
        }

        private AABB result() {
            return bounds.isDefined() ? bounds.build() : new AABB(-0.5, 0, -0.5, 0.5, 1, 0.5);
        }

        @Override
        public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type,
                                    int light, int overlay, int color, @Nullable TextureAtlasSprite sprite,
                                    int outline, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
            measure(model, state, pose);
        }
    }
}
