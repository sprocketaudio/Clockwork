package net.sprocketgames.clockwork.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.MultiblockChestResources;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState.ChestMaterialType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Ghosts share the baked world tiles and the vanilla closed chest geometry. */
public final class MiniaturePlacementModels {
    private static final Map<BlockState, Mesh> MODELS = new ConcurrentHashMap<>();
    private static @Nullable EntityModelSet chestModelSet;
    private static @Nullable MultiblockChestResources<ChestModel> chestModels;

    private MiniaturePlacementModels() {}

    static void cache(BlockState state, List<Part> parts, Map<BlockPos, BlockState> structure,
                      CenteredMiniature layout, Rotation rotation) {
        double halfBlock = CenteredMiniature.SCALE * 0.5;
        var chests = structure.entrySet().stream().filter(entry -> entry.getValue().getBlock() instanceof CopperChestBlock)
                .map(entry -> {
                    var pos = entry.getKey();
                    var chest = entry.getValue();
                    var center = layout.position(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, rotation);
                    var facing = rotation.rotate(chest.getValue(ChestBlock.FACING));
                    var type = chest.getValue(ChestBlock.TYPE);
                    return new Chest(center.subtract(halfBlock, 0, halfBlock), facing, type,
                            Sheets.chooseSprite(chestMaterial((CopperChestBlock) chest.getBlock()), type));
                }).toList();
        MODELS.put(state, new Mesh(List.copyOf(parts), chests));
    }

    public static ChestMaterialType chestMaterial(CopperChestBlock chest) {
        return switch (chest.getState()) {
            case UNAFFECTED -> ChestMaterialType.COPPER_UNAFFECTED;
            case EXPOSED -> ChestMaterialType.COPPER_EXPOSED;
            case WEATHERED -> ChestMaterialType.COPPER_WEATHERED;
            case OXIDIZED -> ChestMaterialType.COPPER_OXIDIZED;
        };
    }

    static @Nullable Mesh get(BlockState state) {
        return MODELS.get(state);
    }

    private static ChestModel chestModel(Minecraft client, ChestType type) {
        var set = client.getEntityModels();
        if (chestModelSet != set || chestModels == null) {
            chestModelSet = set;
            chestModels = ChestRenderer.LAYERS.map(layer -> {
                var model = new ChestModel(set.bakeLayer(layer));
                model.setupAnim(0F);
                return model;
            });
        }
        return chestModels.select(type);
    }

    record Mesh(List<Part> parts, List<Chest> chests) {
        void renderBlocks(Minecraft client, BlockState state, BlockPos origin, PoseStack pose, VertexConsumer buffer, int color) {
            var colors = client.getBlockColors();
            var grass = colors.getTintSource(state, 0);
            var foliage = colors.getTintSource(state, 1);
            int grassTint = grass == null ? -1 : grass.colorInWorld(state, client.level, origin) | 0xff000000;
            int foliageTint = foliage == null ? -1 : foliage.colorInWorld(state, client.level, origin) | 0xff000000;
            var matrix = pose.last().pose();
            var scratch = new Vector3f();
            for (var part : parts) {
                for (var quad : part.quads()) {
                    var direction = quad.direction();
                    int tint = switch (quad.materialInfo().tintIndex()) {
                        case 0 -> ARGB.multiply(color, grassTint);
                        case 1 -> ARGB.multiply(color, foliageTint);
                        default -> color;
                    };
                    for (int vertex = 0; vertex < 4; vertex++) {
                        var pos = quad.position(vertex);
                        matrix.transformPosition(pos.x() + part.x(), pos.y(), pos.z() + part.z(), scratch);
                        long uv = quad.packedUV(vertex);
                        buffer.addVertex(scratch.x, scratch.y, scratch.z, ARGB.multiply(tint, quad.bakedColors().color(vertex)),
                                UVPair.unpackU(uv), UVPair.unpackV(uv), OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT,
                                direction.getStepX(), direction.getStepY(), direction.getStepZ());
                    }
                }
            }
        }
    }

    record Part(int x, int z, List<BakedQuad> quads) {}

    record Chest(Vec3 origin, Direction facing, ChestType type, SpriteId sprite) {
        void render(Minecraft client, PoseStack pose, VertexConsumer buffer, int color) {
            pose.pushPose();
            pose.translate(origin.x, origin.y, origin.z);
            float scale = (float) CenteredMiniature.SCALE;
            pose.scale(scale, scale, scale);
            pose.mulPose(ChestRenderer.modelTransformation(facing));
            chestModel(client, type).renderToBuffer(pose, client.getAtlasManager().get(sprite).wrap(buffer),
                    LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
            pose.popPose();
        }
    }
}
