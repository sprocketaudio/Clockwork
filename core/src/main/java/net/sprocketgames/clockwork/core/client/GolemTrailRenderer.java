package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.trail.GolemTrails;
import net.sprocketgames.clockwork.core.trail.TrailData;
import net.sprocketgames.clockwork.core.trail.TrailSurface;
import net.minecraft.world.level.block.Blocks;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class GolemTrailRenderer {
    private static final float GRID_STEP = 1F / TrailData.SUBDIVISIONS;
    private static final int MAX_ALPHA = 235;

    private GolemTrailRenderer() {}

    @SubscribeEvent
    public static void addGeometry(AddSectionGeometryEvent event) {
        var origin = event.getSectionOrigin();
        var chunk = event.getLevel().getChunk(origin.getX() >> 4, origin.getZ() >> 4, ChunkStatus.FULL, false);
        var trail = chunk == null ? null : chunk.getExistingDataOrNull(GolemTrails.WEAR);
        if (trail == null) {
            return;
        }
        var surfaces = trail.surfaces(origin.getY() >> 4);
        if (surfaces.isEmpty()) {
            return;
        }
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        var chunkPos = chunk.getPos();
        event.addRenderer(context -> {
            for (var surface : surfaces) {
                var ground = surface.position(chunkPos);
                var above = ground.above();
                var region = context.getRegion();
                var cover = region.getBlockState(above);
                float snow = TrailSurface.snowHeight(cover);
                var material = snow > 0 ? Blocks.SNOW_BLOCK : TrailSurface.material(region.getBlockState(ground));
                if (material != null && region.getFluidState(above).isEmpty()
                        && (snow > 0 || !cover.isSolidRender())) {
                    var sprite = models.get(material.defaultBlockState()).particleMaterial().sprite();
                    int tint = 0xFFFFFF;
                    if (material == Blocks.SNOW_BLOCK) tint = 0x9CB5C5;
                    if (material == Blocks.GRAVEL) tint = 0xB6AFAB;
                    int light = LevelRenderer.getLightCoords(region, snow == 1 ? above.above() : above);
                    float height = Math.max(snow, TrailSurface.miniatureFloorHeight(cover));
                    renderSurface(context, surface.wear(), ground.getX() & 15, (ground.getY() & 15) + 1.002F + height,
                            ground.getZ() & 15, sprite, light, tint);
                }
            }
        });
    }

    private static void renderSurface(AddSectionGeometryEvent.SectionRenderingContext context, byte[] wear,
                                      int x, float y, int z, TextureAtlasSprite sprite, int light, int tint) {
        VertexConsumer buffer = null;
        for (int v = 0; v < TrailData.SUBDIVISIONS; v++) {
            for (int u = 0; u < TrailData.SUBDIVISIONS; u++) {
                int index = v * TrailData.SIDE + u;
                int nw = wear[index];
                int ne = wear[index + 1];
                int sw = wear[index + TrailData.SIDE];
                int se = wear[index + TrailData.SIDE + 1];
                if ((nw | ne | sw | se) == 0) {
                    continue;
                }
                if (buffer == null) {
                    buffer = context.getOrCreateChunkBuffer(ChunkSectionLayer.TRANSLUCENT);
                }
                float u0 = u * GRID_STEP, u1 = u0 + GRID_STEP;
                float v0 = v * GRID_STEP, v1 = v0 + GRID_STEP;
                vertex(buffer, sprite, light, tint, x, y, z, u0, v0, nw);
                vertex(buffer, sprite, light, tint, x, y, z, u0, v1, sw);
                vertex(buffer, sprite, light, tint, x, y, z, u1, v1, se);
                vertex(buffer, sprite, light, tint, x, y, z, u1, v0, ne);
            }
        }
    }

    private static void vertex(VertexConsumer buffer, TextureAtlasSprite sprite, int light, int tint,
                               int x, float y, int z, float u, float v, int wear) {
        int alpha = Math.min(TrailData.MAX_VISIBLE_WEAR, wear) * MAX_ALPHA / TrailData.MAX_VISIBLE_WEAR;
        buffer.addVertex(x + u, y, z + v).setColor(tint >> 16, tint >> 8 & 255, tint & 255, alpha)
                .setUv(sprite.getU(u), sprite.getV(v)).setLight(light).setNormal(0, 1, 0);
    }
}
