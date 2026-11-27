package net.sprocketgames.clockwork.core.client;

import com.mojang.math.Quadrant;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import java.util.function.Function;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.quad.BakedColors;
import net.neoforged.neoforge.client.model.quad.BakedNormals;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

public final class CapturedMiniatureModels {
    private static final Direction[] FACES = Direction.values();
    private static final ModelState NO_ROTATION = new ModelState() {};
    private static final ModelBaker.Interner CUBOID_INTERNER = new ModelBaker.Interner() {
        @Override
        public Vector3fc vector(Vector3fc vertex) {
            return vertex;
        }

        @Override
        public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
            return material;
        }
    };

    private CapturedMiniatureModels() {
    }

    public static void bake(ModelEvent.ModifyBakingResult event, Map<BlockPos, BlockState> structure, Definition definition,
                            BlockState variant, boolean preview, java.util.function.Predicate<BlockState> staticGeometry) {
        bake(event, structure, definition, variant, preview, null, staticGeometry);
    }

    static void bakeVariantWithHangingBell(ModelEvent.ModifyBakingResult event, Map<BlockPos, BlockState> structure,
                                          Definition definition, BlockState variant, Vec3 bellAnchor) {
        bake(event, structure, definition, variant, false, bellAnchor, state -> true);
    }

    private static void bake(ModelEvent.ModifyBakingResult event, Map<BlockPos, BlockState> structure, Definition definition,
                             BlockState variant, boolean preview, @Nullable Vec3 bellAnchor,
                             java.util.function.Predicate<BlockState> staticGeometry) {
        var models = event.getBakingResult();
        var bell = bellAnchor != null || structure.values().stream().anyMatch(state -> state.is(Blocks.BELL))
                ? bellBody(event) : List.<BakedQuad>of();
        var floorBacking = definition.darkGrateFloor ? darkGrateBacking(event) : List.<BakedQuad>of();
        var water = definition.showCapturedWater ? waterSurface(event) : List.<BakedQuad>of();
        var lava = structure.values().stream().anyMatch(state -> state.is(Blocks.LAVA))
                ? List.of(fluidSurface(event, "block/lava_still", ChunkSectionLayer.SOLID, 15)) : List.<BakedQuad>of();
        var particle = models.getBlockStateModel(definition.particle).particleMaterial();
        var layout = definition.layout;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Rotation rotation = CenteredMiniature.rotation(definition.sourceFacing, facing);
            int grid = Math.max(layout.footprintWidth(rotation), layout.footprintDepth(rotation));
            var previewParts = new ArrayList<MiniaturePlacementModels.Part>();
            var tiles = new QuadCollection.Builder[grid][grid];
            for (int x = 0; x < tiles.length; x++) {
                for (int z = 0; z < tiles[x].length; z++) {
                    tiles[x][z] = new QuadCollection.Builder();
                }
            }
            var random = RandomSource.create();
            var parts = new ArrayList<BlockStateModelPart>();
            structure.forEach((pos, state) -> {
                if (!staticGeometry.test(state)) {
                    return;
                }
                Vector3f center = position(layout, new Vector3f(0.5F, 0.5F, 0.5F), pos, rotation);
                int tileX = (int) center.x;
                int tileZ = (int) center.z;
                var tile = tiles[tileX][tileZ];
                appendBlock(event.getBakingResult()::getBlockStateModel, structure, layout, rotation, tile, tileX, tileZ, random, parts, pos, state);
                append(tile, details(pos, state, bell, floorBacking, water, lava), state, pos, rotation, tileX, tileZ, layout);
            });
            if (bellAnchor != null) {
                appendHangingBell(event, bell, definition, bellAnchor, rotation, tiles, random, parts);
            }
            for (int x = 0; x < tiles.length; x++) {
                for (int z = 0; z < tiles[x].length; z++) {
                    BlockState tile = variant.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                            .setValue(definition.tileX, x).setValue(definition.tileZ, z);
                    var geometry = tiles[x][z].build();
                    models.blockStateModels().put(tile, new SingleVariant(new SimpleModelWrapper(geometry, false, particle)));
                    if (preview && !geometry.getQuads(null).isEmpty()) {
                        previewParts.add(new MiniaturePlacementModels.Part(x, z, geometry.getQuads(null)));
                    }
                }
            }
            if (preview) {
                var extra = new QuadCollection.Builder();
                structure.forEach((pos, state) -> {
                    if (!staticGeometry.test(state)) {
                        appendBlock(event.getBakingResult()::getBlockStateModel, structure, layout, rotation, extra, 0, 0, random, parts, pos, state);
                    }
                });
                var extras = extra.build().getQuads(null);
                if (!extras.isEmpty()) {
                    previewParts.add(new MiniaturePlacementModels.Part(0, 0, extras));
                }
                MiniaturePlacementModels.cache(variant.setValue(BlockStateProperties.HORIZONTAL_FACING, facing),
                        previewParts, structure, layout, rotation);
            }
        }
    }

    private static void appendHangingBell(ModelEvent.ModifyBakingResult event, List<BakedQuad> body, Definition definition,
                                          Vec3 anchor, Rotation rotation, QuadCollection.Builder[][] tiles, RandomSource random,
                                          List<BlockStateModelPart> parts) {
        var state = Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING)
                .setValue(BellBlock.FACING, definition.sourceFacing);
        var layout = definition.layout;
        var center = layout.position(anchor.x + 0.5, anchor.y + 0.5, anchor.z + 0.5, rotation);
        int tileX = (int) center.x;
        int tileZ = (int) center.z;
        var tile = tiles[tileX][tileZ];
        var pos = BlockPos.containing(anchor);
        random.setSeed(state.getSeed(pos));
        parts.clear();
        event.getBakingResult().getBlockStateModel(state).collectParts(BlockAndTintGetter.EMPTY, pos, state, random, parts);
        for (var part : parts) {
            append(tile, part.getQuads(null), state, anchor.x, anchor.y, anchor.z, rotation, tileX, tileZ, layout);
        }
        append(tile, body, state, anchor.x, anchor.y, anchor.z, rotation, tileX, tileZ, layout);
    }

    private static List<BakedQuad> details(BlockPos pos, BlockState state, List<BakedQuad> bell,
                                          List<BakedQuad> floorBacking, List<BakedQuad> water, List<BakedQuad> lava) {
        if (state.is(Blocks.BELL)) {
            return bell;
        }
        if (state.is(Blocks.LAVA)) {
            return lava;
        }
        if (!floorBacking.isEmpty() && pos.getY() == 0 && state.getBlock() instanceof TrapDoorBlock
                && state.getValue(TrapDoorBlock.HALF) == Half.TOP && !state.getValue(TrapDoorBlock.OPEN)) {
            return floorBacking;
        }
        return !water.isEmpty() && state.getFluidState().is(Fluids.WATER) ? water : List.of();
    }

    public static BlockStateModelPart bakeOverlay(ModelEvent.ModifyBakingResult event, Map<BlockPos, BlockState> structure,
                                                  CenteredMiniature layout, Rotation rotation) {
        return bakeOverlay(event, structure, layout, rotation, 0xFFFFFFFF);
    }

    public static BlockStateModelPart bakeOverlay(ModelEvent.ModifyBakingResult event, Map<BlockPos, BlockState> structure,
                                                  CenteredMiniature layout, Rotation rotation, int tint) {
        return bakeOverlay(event.getBakingResult()::getBlockStateModel, structure, layout, rotation, tint);
    }

    public static BlockStateModelPart bakeOverlay(Function<BlockState, BlockStateModel> models, Map<BlockPos, BlockState> structure,
                                                  CenteredMiniature layout, Rotation rotation) {
        return bakeOverlay(models, structure, layout, rotation, 0xFFFFFFFF);
    }

    private static BlockStateModelPart bakeOverlay(Function<BlockState, BlockStateModel> models, Map<BlockPos, BlockState> structure,
                                                   CenteredMiniature layout, Rotation rotation, int tint) {
        var overlay = new QuadCollection.Builder();
        var random = RandomSource.create();
        var parts = new ArrayList<BlockStateModelPart>();
        structure.forEach((pos, state) -> appendBlock(models, structure, layout, rotation, overlay, 0, 0, random, parts, pos, state));
        var particle = models.apply(Blocks.DIRT.defaultBlockState()).particleMaterial();
        var quads = overlay.build();
        if (tint == 0xFFFFFFFF) {
            return new SimpleModelWrapper(quads, false, particle);
        }
        var tinted = new QuadCollection.Builder();
        for (var quad : quads.getQuads(null)) {
            var colors = quad.bakedColors();
            tinted.addUnculledFace(new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(),
                    quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
                    quad.direction(), quad.materialInfo(), quad.bakedNormals(), BakedColors.of(
                            ARGB.multiply(colors.color(0), tint), ARGB.multiply(colors.color(1), tint),
                            ARGB.multiply(colors.color(2), tint), ARGB.multiply(colors.color(3), tint))));
        }
        return new SimpleModelWrapper(tinted.build(), false, particle);
    }

    private static void appendBlock(Function<BlockState, BlockStateModel> models, Map<BlockPos, BlockState> structure,
                                    CenteredMiniature layout, Rotation rotation, QuadCollection.Builder tile,
                                    int tileX, int tileZ, RandomSource random, List<BlockStateModelPart> parts, BlockPos pos, BlockState state) {
        random.setSeed(state.getSeed(pos));
        parts.clear();
        models.apply(state).collectParts(BlockAndTintGetter.EMPTY, pos, state, random, parts);
        for (var part : parts) {
            append(tile, part.getQuads(null), state, pos, rotation, tileX, tileZ, layout);
            for (Direction face : FACES) {
                BlockState neighbor = structure.getOrDefault(pos.relative(face), Blocks.AIR.defaultBlockState());
                if (Block.shouldRenderFace(EmptyBlockGetter.INSTANCE, pos, state, neighbor, face)) {
                    append(tile, part.getQuads(face), state, pos, rotation, tileX, tileZ, layout);
                }
            }
        }
    }

    private static void append(QuadCollection.Builder tile, List<BakedQuad> quads, BlockState state, BlockPos pos,
                               Rotation rotation, int tileX, int tileZ, CenteredMiniature layout) {
        append(tile, quads, state, pos.getX(), pos.getY(), pos.getZ(), rotation, tileX, tileZ, layout);
    }

    private static void append(QuadCollection.Builder tile, List<BakedQuad> quads, BlockState state, double x, double y, double z,
                               Rotation rotation, int tileX, int tileZ, CenteredMiniature layout) {
        for (BakedQuad quad : quads) {
            Vector3f a = position(layout, quad.position0(), x, y, z, rotation).sub(tileX, 0, tileZ);
            Vector3f b = position(layout, quad.position1(), x, y, z, rotation).sub(tileX, 0, tileZ);
            Vector3f c = position(layout, quad.position2(), x, y, z, rotation).sub(tileX, 0, tileZ);
            Vector3f d = position(layout, quad.position3(), x, y, z, rotation).sub(tileX, 0, tileZ);
            var material = quad.materialInfo();
            var colors = quad.bakedColors();
            if (material.isTinted() && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.LEAF_LITTER))) {
                int tintIndex = state.is(Blocks.GRASS_BLOCK) ? 0 : 1;
                material = new BakedQuad.MaterialInfo(material.sprite(), material.layer(), material.itemRenderType(), tintIndex,
                        material.shade(), material.lightEmission(), false);
            } else if (material.isTinted()) {
                var source = Minecraft.getInstance().getBlockColors().getTintSource(state, material.tintIndex());
                if (source != null) {
                    int tint = source.color(state);
                    colors = BakedColors.of(ARGB.multiply(colors.color(0), tint), ARGB.multiply(colors.color(1), tint),
                            ARGB.multiply(colors.color(2), tint), ARGB.multiply(colors.color(3), tint));
                }
                material = new BakedQuad.MaterialInfo(material.sprite(), material.layer(), material.itemRenderType(), -1,
                        material.shade(), material.lightEmission(), false);
            }
            tile.addUnculledFace(new BakedQuad(a, b, c, d, quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
                    rotation.rotate(quad.direction()), material, BakedNormals.of(BakedNormals.computeQuadNormal(a, b, c, d)), colors));
        }
    }

    private static Vector3f position(CenteredMiniature layout, Vector3fc vertex, BlockPos pos, Rotation rotation) {
        return position(layout, vertex, pos.getX(), pos.getY(), pos.getZ(), rotation);
    }

    private static Vector3f position(CenteredMiniature layout, Vector3fc vertex, double x, double y, double z, Rotation rotation) {
        var local = layout.position(x + vertex.x(), y + vertex.y(), z + vertex.z(), rotation);
        return new Vector3f((float) local.x, (float) local.y, (float) local.z);
    }

    public record Definition(Block block, CenteredMiniature layout, Direction sourceFacing,
                             IntegerProperty tileX, IntegerProperty tileZ, BlockState particle,
                             boolean darkGrateFloor, boolean showCapturedWater) {
        public Definition(Block block, CenteredMiniature layout, Direction sourceFacing, IntegerProperty tileX,
                          IntegerProperty tileZ, BlockState particle, boolean darkGrateFloor) {
            this(block, layout, sourceFacing, tileX, tileZ, particle, darkGrateFloor, false);
        }
    }

    private static List<BakedQuad> waterSurface(ModelEvent.ModifyBakingResult event) {
        // The top-half trapdoors cover the water except where their cutout texture has holes.
        var surface = fluidSurface(event, "block/water_still", ChunkSectionLayer.TRANSLUCENT, 0);
        int tint = 0xff3f76e4;
        return List.of(new BakedQuad(surface.position0(), surface.position1(), surface.position2(), surface.position3(),
                surface.packedUV0(), surface.packedUV1(), surface.packedUV2(), surface.packedUV3(), surface.direction(),
                surface.materialInfo(), surface.bakedNormals(), BakedColors.of(tint, tint, tint, tint)));
    }

    private static BakedQuad fluidSurface(ModelEvent.ModifyBakingResult event, String texture, ChunkSectionLayer layer, int light) {
        var from = new Vector3f(0, 14, 0);
        var to = new Vector3f(16, 14, 16);
        var sprite = event.getTextureGetter().apply(Identifier.withDefaultNamespace(texture));
        var sheet = layer == ChunkSectionLayer.TRANSLUCENT ? Sheets.translucentBlockItemSheet() : Sheets.cutoutBlockItemSheet();
        var material = new BakedQuad.MaterialInfo(sprite, layer, sheet, -1, false, light, false);
        return FaceBakery.bakeQuad(CUBOID_INTERNER, from, to, FaceBakery.defaultFaceUV(from, to, Direction.UP),
                Quadrant.R0, material, Direction.UP, NO_ROTATION, null);
    }

    private static List<BakedQuad> darkGrateBacking(ModelEvent.ModifyBakingResult event) {
        // Put the backing halfway between the terrain and the top of the grate.
        float y = (float) (16 * (1 - CenteredMiniature.SURFACE_CLEARANCE / (2 * CenteredMiniature.SCALE)));
        var from = new Vector3f(0, y, 0);
        var to = new Vector3f(16, y, 16);
        var sprite = event.getTextureGetter().apply(Identifier.withDefaultNamespace("block/black_concrete"));
        var material = new BakedQuad.MaterialInfo(sprite, ChunkSectionLayer.SOLID, Sheets.cutoutBlockItemSheet(), -1, false, 0, false);
        return List.of(FaceBakery.bakeQuad(CUBOID_INTERNER, from, to, FaceBakery.defaultFaceUV(from, to, Direction.UP),
                Quadrant.R0, material, Direction.UP, NO_ROTATION, null));
    }

    private static List<BakedQuad> bellBody(ModelEvent.ModifyBakingResult event) {
        var quads = new ArrayList<BakedQuad>();
        // The vanilla block-state model contains only the bell's mounting hardware.
        bellCuboid(event, quads, new Vector3f(5, 6, 5), new Vector3f(11, 13, 11));
        bellCuboid(event, quads, new Vector3f(4, 4, 4), new Vector3f(12, 6, 12));
        return quads;
    }

    private static void bellCuboid(ModelEvent.ModifyBakingResult event, List<BakedQuad> quads, Vector3f from, Vector3f to) {
        for (Direction face : FACES) {
            String texture = switch (face) {
                case UP -> "top";
                case DOWN -> "bottom";
                default -> "side";
            };
            var sprite = event.getTextureGetter().apply(Identifier.withDefaultNamespace("block/bell_" + texture));
            var material = new BakedQuad.MaterialInfo(sprite, ChunkSectionLayer.SOLID, Sheets.cutoutBlockItemSheet(), -1, true, 0, false);
            quads.add(FaceBakery.bakeQuad(CUBOID_INTERNER, from, to, FaceBakery.defaultFaceUV(from, to, face),
                    Quadrant.R0, material, face, NO_ROTATION, null));
        }
    }
}
