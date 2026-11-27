package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

final class AnimalItemRenderer implements SpecialModelRenderer<AnimalData> {
    private final float scale;
    private final CameraRenderState camera = new CameraRenderState();

    AnimalItemRenderer(float scale) {
        this.scale = scale;
    }

    @Override
    public void submit(@Nullable AnimalData data, PoseStack pose, SubmitNodeCollector collector, int light, int overlay,
                       boolean foil, int outline) {
        if (data == null) {
            return;
        }
        var state = AnimalModel.extract(data, light, 0, 0, 0);
        if (state != null) {
            state.outlineColor = outline;
            pose.pushPose();
            pose.translate(0.5, 0.15, 0.5);
            AnimalModel.submit(state, pose, collector, camera, scale);
            pose.popPose();
        }
    }

    @Override
    public void getExtents(Consumer<Vector3fc> points) {
        points.accept(new Vector3f(0.1F, 0.1F, 0.1F));
        points.accept(new Vector3f(0.9F, 0.9F, 0.9F));
    }

    @Override
    public @Nullable AnimalData extractArgument(ItemStack stack) {
        return AnimalData.read(stack);
    }

    enum Model implements SpecialModelRenderer.Unbaked<AnimalData> {
        MINIATURE(0.63F), CAGED(0.43F);

        static final MapCodec<Model> MINIATURE_CODEC = MapCodec.unit(MINIATURE);
        static final MapCodec<Model> CAGED_CODEC = MapCodec.unit(CAGED);
        private final float scale;

        Model(float scale) {
            this.scale = scale;
        }

        @Override
        public SpecialModelRenderer<AnimalData> bake(BakingContext context) {
            return new AnimalItemRenderer(scale);
        }

        @Override
        public MapCodec<Model> type() {
            return this == MINIATURE ? MINIATURE_CODEC : CAGED_CODEC;
        }
    }
}
