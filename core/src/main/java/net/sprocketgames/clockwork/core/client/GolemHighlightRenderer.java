package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class GolemHighlightRenderer {
    private static final long DURATION_MILLIS = 30_000;
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "pipeline/golem_highlight"))
            .withDepthStencilState(Optional.empty())
            .build();
    private static final RenderType LINES = RenderType.create("clockwork_golem_highlight",
            RenderSetup.builder(PIPELINE).createRenderSetup());
    private static @Nullable ActiveHighlight active;

    private GolemHighlightRenderer() {}

    @SubscribeEvent
    public static void registerPipeline(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
    }

    @SubscribeEvent
    public static void registerPayload(RegisterClientPayloadHandlersEvent event) {
        event.register(GolemRoster.Highlight.TYPE, (packet, context) -> {
            var level = Minecraft.getInstance().level;
            if (level != null) active = new ActiveHighlight(level, packet, Util.getMillis() + DURATION_MILLIS);
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        var highlight = active;
        if (highlight == null) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || level != highlight.level() || Util.getMillis() >= highlight.expiresAt()) {
            active = null;
            return;
        }
        var target = highlight.target();
        VoxelShape shape;
        if (target.entityId() >= 0) {
            if (!(level.getEntity(target.entityId()) instanceof MiniatureGolem golem)
                    || !golem.isAlive() || !target.worker().equals(golem.getUUID())) return;
            var offset = golem.getPosition(client.getDeltaTracker().getGameTimeDeltaPartialTick(false)).subtract(golem.position());
            shape = Shapes.create(golem.getBoundingBox().move(offset).inflate(0.025));
        } else {
            var pos = target.position();
            if (!level.hasChunkAt(pos)) return;
            var state = level.getBlockState(pos);
            if (!state.is(CoreContent.MINIATURE_STATUE.get())) {
                active = null;
                return;
            }
            var statue = state.getShape(level, pos);
            if (statue.isEmpty()) return;
            shape = Shapes.create(statue.bounds().move(pos).inflate(0.025));
        }
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var buffers = client.renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        ShapeRenderer.renderShape(pose, buffers.getBuffer(LINES), shape, -camera.x, -camera.y, -camera.z, 0xffffca7a, 3.0F);
        buffers.endBatch(LINES);
    }

    private record ActiveHighlight(ClientLevel level, GolemRoster.Highlight target, long expiresAt) {}
}
