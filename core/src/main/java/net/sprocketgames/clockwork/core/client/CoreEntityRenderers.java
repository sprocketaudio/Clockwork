package net.sprocketgames.clockwork.core.client;

import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import net.minecraft.client.renderer.entity.CopperGolemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent;
import net.minecraft.resources.Identifier;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class CoreEntityRenderers {
    private CoreEntityRenderers() {
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CoreContent.MINIATURE_GOLEM.get(), CopperGolemRenderer::new);
        event.registerBlockEntityRenderer(CoreContent.MINIATURE_STATUE_DATA.get(), MiniatureStatueRenderer::new);
        event.registerBlockEntityRenderer(CoreContent.MINIATURE_ANIMAL_MARKER.get(), MiniatureAnimalRenderer::new);
        event.registerBlockEntityRenderer(CoreContent.TOWN_HALL_MARKER.get(), TownHallDecorationRenderer::new);
        event.registerBlockEntityRenderer(CoreContent.SHRINKING_MACHINE_DATA.get(), ShrinkingMachineRenderer::new);
    }

    @SubscribeEvent
    public static void registerStandaloneModels(ModelEvent.RegisterStandalone event) {
        ShrinkingMachineRenderer.registerModels(event);
    }

    @SubscribeEvent
    public static void registerItemModels(RegisterSpecialModelRendererEvent event) {
        event.register(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "miniature_statue"),
                MiniatureStatueItemRenderer.Unbaked.CODEC);
        event.register(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "miniature_animal"), AnimalItemRenderer.Model.MINIATURE_CODEC);
        event.register(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "caged_animal"), AnimalItemRenderer.Model.CAGED_CODEC);
    }
}
