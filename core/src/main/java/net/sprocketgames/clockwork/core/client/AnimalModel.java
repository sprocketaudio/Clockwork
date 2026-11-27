package net.sprocketgames.clockwork.core.client;

import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.animal.Animal;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class AnimalModel {
    private static final com.google.common.cache.Cache<AnimalData, Animal> MODELS =
            CacheBuilder.newBuilder().maximumSize(128).build();
    private static @Nullable ClientLevel modelLevel;

    private AnimalModel() {}

    @SubscribeEvent
    public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        MODELS.invalidateAll();
        modelLevel = null;
    }

    public static @Nullable EntityRenderState extract(AnimalData data, int light, float facing, float age, float movement) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level != modelLevel) {
            MODELS.invalidateAll();
            modelLevel = level;
        }
        if (level == null) {
            return null;
        }
        var animal = MODELS.getIfPresent(data);
        if (animal == null) {
            animal = data.renderModel(level);
            if (animal == null) {
                return null;
            }
            MODELS.put(data, animal);
        }
        var state = client.getEntityRenderDispatcher().extractEntity(animal, 0);
        state.lightCoords = light;
        state.nameTag = null;
        state.ageInTicks = age;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = facing;
            living.walkAnimationPos = age * 0.38F;
            living.walkAnimationSpeed = movement;
        }
        return state;
    }

    public static void submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, float scale) {
        pose.pushPose();
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getEntityRenderDispatcher().submit(state, camera, 0, 0, 0, pose, collector);
        pose.popPose();
    }
}
