package net.sprocketgames.clockwork.core.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.building.MiniatureOutline;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class MiniatureOutlineRenderer {
    private MiniatureOutlineRenderer() {
    }

    @SubscribeEvent
    public static void extract(ExtractBlockOutlineRenderStateEvent event) {
        var state = event.getBlockState();
        if (!(state.getBlock() instanceof MiniatureOutline building)) {
            return;
        }
        var highlight = building.buildingOutline(state, event.getLevel(), event.getBlockPos());
        var shape = highlight.shape();
        if (shape.isEmpty()) {
            return;
        }
        var bounds = shape.bounds();
        var origin = highlight.origin();
        if (!event.getLevel().hasChunksAt(origin.offset(Mth.floor(bounds.minX), 0, Mth.floor(bounds.minZ)),
                origin.offset(Mth.ceil(bounds.maxX) - 1, 0, Mth.ceil(bounds.maxZ) - 1))) {
            return;
        }
        float lineWidth = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;
        event.addCustomRenderer((vanilla, buffer, pose, translucent, levelState) -> {
            if (vanilla.isTranslucent() == translucent) {
                var camera = levelState.cameraRenderState.pos;
                double x = origin.getX() - camera.x;
                double y = origin.getY() - camera.y;
                double z = origin.getZ() - camera.z;
                if (vanilla.highContrast()) {
                    ShapeRenderer.renderShape(pose, buffer.getBuffer(RenderTypes.secondaryBlockOutline()),
                            shape, x, y, z, ARGB.black(255), 7.0F);
                }
                int color = vanilla.highContrast() ? 0xff57ffe1 : ARGB.black(102);
                ShapeRenderer.renderShape(pose, buffer.getBuffer(RenderTypes.lines()), shape, x, y, z, color, lineWidth);
                buffer.endLastBatch();
            }
            return true;
        });
    }
}
