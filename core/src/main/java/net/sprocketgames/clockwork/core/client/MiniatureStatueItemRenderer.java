package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.function.Consumer;
import net.minecraft.client.model.object.statue.CopperGolemStatueModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.animal.golem.CopperGolemOxidationLevels;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueItem;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

final class MiniatureStatueItemRenderer implements SpecialModelRenderer<MiniatureStatueItemRenderer.Appearance> {
    private final EnumMap<Pose, CopperGolemStatueModel> models;

    private MiniatureStatueItemRenderer(BakingContext context) {
        models = MiniatureStatueModels.bake(context.entityModelSet()::bakeLayer);
    }

    @Override
    public void submit(@Nullable Appearance appearance, PoseStack pose, SubmitNodeCollector collector, int light, int overlay,
                       boolean foil, int outline) {
        if (appearance == null) return;
        collector.submitModel(models.get(appearance.pose()), Unit.INSTANCE, pose,
                CopperGolemOxidationLevels.getOxidationLevel(appearance.finish()).texture(), light, overlay, outline, null);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> points) {
        var pose = new PoseStack();
        for (var model : models.values()) {
            model.setupAnim(Unit.INSTANCE);
            model.root().getExtentsForGui(pose, points);
        }
    }

    @Override
    public Appearance extractArgument(ItemStack stack) {
        return new Appearance(MiniatureStatueItem.pose(stack), MiniatureStatueItem.finish(stack));
    }

    record Appearance(Pose pose, WeatherState finish) {}

    record Unbaked() implements SpecialModelRenderer.Unbaked<Appearance> {
        static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<Appearance> bake(BakingContext context) {
            return new MiniatureStatueItemRenderer(context);
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
