package net.sprocketgames.clockwork.core.client;

import java.util.EnumMap;
import java.util.function.Function;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.statue.CopperGolemStatueModel;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;

final class MiniatureStatueModels {
    private MiniatureStatueModels() {}

    static EnumMap<Pose, CopperGolemStatueModel> bake(Function<ModelLayerLocation, ModelPart> bakeLayer) {
        var models = new EnumMap<Pose, CopperGolemStatueModel>(Pose.class);
        models.put(Pose.STANDING, new CopperGolemStatueModel(bakeLayer.apply(ModelLayers.COPPER_GOLEM)));
        models.put(Pose.RUNNING, new CopperGolemStatueModel(bakeLayer.apply(ModelLayers.COPPER_GOLEM_RUNNING)));
        models.put(Pose.SITTING, new CopperGolemStatueModel(bakeLayer.apply(ModelLayers.COPPER_GOLEM_SITTING)));
        models.put(Pose.STAR, new CopperGolemStatueModel(bakeLayer.apply(ModelLayers.COPPER_GOLEM_STAR)));
        return models;
    }
}
