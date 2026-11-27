package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.townhall.TownHallFence;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class TownHallFenceRenderer {
    private static final float SCALE = (float)CenteredMiniature.SCALE;
    private static final float OUTSET = SCALE / 2F;
    private static final float POST_RADIUS = SCALE * 2F / 16F;
    private static final float RAIL_RADIUS = SCALE / 16F;
    private static final int POSTS_PER_COLUMN = 8;

    private TownHallFenceRenderer() {}

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(TownHallFence.Update.TYPE, (packet, context) -> update(packet));
    }

    private static void update(TownHallFence.Update packet) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null) {
            return;
        }
        var pos = packet.chunk();
        var chunk = level.getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
        if (chunk == null || (packet.edges().length != 0 && packet.edges().length != 256)) {
            return;
        }
        var dirtySections = new IntOpenHashSet();
        var old = chunk.getExistingDataOrNull(TownHallFence.CLIENT_EDGES);
        if (old != null) {
            noteSections(level, chunk, old, dirtySections);
        }
        if (packet.edges().length == 0) {
            chunk.removeData(TownHallFence.CLIENT_EDGES);
        } else {
            chunk.setData(TownHallFence.CLIENT_EDGES, packet.edges());
            noteSections(level, chunk, packet.edges(), dirtySections);
        }
        dirtySections.forEach(y -> client.levelRenderer.setSectionDirty(pos.x(), y, pos.z()));
    }

    private static void noteSections(LevelReader level, ChunkAccess chunk, byte[] edges, IntOpenHashSet dirty) {
        for (int i = 0; i < edges.length; i++) {
            if (edges[i] != 0) {
                dirty.add(TownHallFence.groundHeight(level, chunk, i & 15, i >> 4, edges[i]) >> 4);
            }
        }
    }

    @SubscribeEvent
    public static void addGeometry(AddSectionGeometryEvent event) {
        var origin = event.getSectionOrigin();
        var chunk = event.getLevel().getChunk(origin.getX() >> 4, origin.getZ() >> 4, ChunkStatus.FULL, false);
        var edges = chunk == null ? null : chunk.getExistingDataOrNull(TownHallFence.CLIENT_EDGES);
        if (edges == null) {
            return;
        }
        var columns = new ArrayList<Column>();
        for (int i = 0; i < edges.length; i++) {
            if (edges[i] == 0) {
                continue;
            }
            int x = i & 15, z = i >> 4;
            int groundY = TownHallFence.groundHeight(event.getLevel(), chunk, x, z, edges[i]);
            if (groundY >= origin.getY() && groundY < origin.getY() + 16) {
                columns.add(new Column(x, groundY + 1 - origin.getY(), z, edges[i]));
            }
        }
        if (columns.isEmpty()) {
            return;
        }
        var sprite = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(Blocks.OAK_PLANKS.defaultBlockState())
                .particleMaterial().sprite();
        event.addRenderer(context -> {
            var buffer = context.getOrCreateChunkBuffer(ChunkSectionLayer.SOLID);
            for (var column : columns) {
                var feet = origin.offset(column.x, column.y, column.z);
                int light = LevelRenderer.getLightCoords(context.getRegion(), feet);
                column.render(new FenceMesh(buffer, sprite, light));
            }
        });
    }

    private record Column(int x, int y, int z, byte edges) {
        void render(FenceMesh mesh) {
            boolean north = has(TownHallFence.NORTH);
            boolean south = has(TownHallFence.SOUTH);
            boolean west = has(TownHallFence.WEST);
            boolean east = has(TownHallFence.EAST);
            if (north) {
                segment(mesh, true, z - OUTSET, x, west, east);
                cornerPosts(mesh, z - OUTSET, west, east);
            }
            if (south) {
                segment(mesh, true, z + 1 + OUTSET, x, west, east);
                cornerPosts(mesh, z + 1 + OUTSET, west, east);
            }
            if (west) {
                segment(mesh, false, x - OUTSET, z, north, south);
            }
            if (east) {
                segment(mesh, false, x + 1 + OUTSET, z, north, south);
            }
        }

        private void cornerPosts(FenceMesh mesh, float z, boolean west, boolean east) {
            if (west) post(mesh, true, x - OUTSET, z);
            if (east) post(mesh, true, x + 1 + OUTSET, z);
        }

        private boolean has(byte edge) {
            return (edges & edge) != 0;
        }

        private void segment(FenceMesh mesh, boolean alongX, float across, float start, boolean cornerStart, boolean cornerEnd) {
            for (int i = 0; i < POSTS_PER_COLUMN; i++) {
                post(mesh, alongX, start + (i + 0.5F) * SCALE, across);
            }
            float from = start - (cornerStart ? OUTSET : 0);
            float to = start + 1 + (cornerEnd ? OUTSET : 0);
            box(mesh, alongX, from, to, across, RAIL_RADIUS, y + SCALE * 6 / 16, y + SCALE * 9 / 16);
            box(mesh, alongX, from, to, across, RAIL_RADIUS, y + SCALE * 12 / 16, y + SCALE * 15 / 16);
        }

        private void post(FenceMesh mesh, boolean alongX, float center, float across) {
            box(mesh, alongX, center - POST_RADIUS, center + POST_RADIUS, across, POST_RADIUS, y, y + SCALE);
        }

        private static void box(FenceMesh mesh, boolean alongX, float from, float to, float across,
                                float radius, float base, float top) {
            if (alongX) {
                mesh.box(from, base, across - radius, to, top, across + radius);
            } else {
                mesh.box(across - radius, base, from, across + radius, top, to);
            }
        }
    }

    private record FenceMesh(VertexConsumer buffer, TextureAtlasSprite texture, int light) {
        void box(float x0, float y0, float z0, float x1, float y1, float z1) {
            face(255, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0);
            face(130, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0);
            face(204, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0, 0, -1);
            face(204, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0, 0, 1);
            face(175, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, -1, 0, 0);
            face(175, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, 1, 0, 0);
        }

        private void face(int shade, float ax, float ay, float az, float bx, float by, float bz,
                          float cx, float cy, float cz, float dx, float dy, float dz, int nx, int ny, int nz) {
            float width = Math.min(1F, (Math.abs(bx - ax) + Math.abs(bz - az)) / SCALE);
            float height = Math.min(1F, (Math.abs(cy - by) + Math.abs(cx - bx) + Math.abs(cz - bz)) / SCALE);
            vertex(ax, ay, az, 0, 0, shade, nx, ny, nz);
            vertex(bx, by, bz, width, 0, shade, nx, ny, nz);
            vertex(cx, cy, cz, width, height, shade, nx, ny, nz);
            vertex(dx, dy, dz, 0, height, shade, nx, ny, nz);
        }

        private void vertex(float x, float y, float z, float u, float v, int shade, int nx, int ny, int nz) {
            buffer.addVertex(x, y, z).setColor(shade, shade, shade, 255).setUv(texture.getU(u), texture.getV(v))
                    .setLight(light).setNormal(nx, ny, nz);
        }
    }
}
