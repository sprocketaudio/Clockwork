package net.sprocketgames.clockwork.colonies.client;

import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.client.CapturedMiniatureModels;
import net.sprocketgames.clockwork.core.client.MiniaturePlacementModels;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState.ChestMaterialType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = ClockworkColonies.MOD_ID, value = Dist.CLIENT)
public final class WorkplaceModels {
    private static volatile Map<Appearance, Map<Direction, List<ChestPart>>> chests = Map.of();
    private static volatile Map<Appearance, Map<Direction, Lamps>> lamps = Map.of();
    private static volatile Map<Integer, Map<Direction, ForgeFurnaces>> forgeFurnaces = Map.of();

    private WorkplaceModels() {
    }

    @SubscribeEvent
    public static void resetGrowthModels(ModelEvent.BakingCompleted event) {
        GrowthModels.invalidate();
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var result = new HashMap<Appearance, Map<Direction, List<ChestPart>>>();
        var lighting = new HashMap<Appearance, Map<Direction, Lamps>>();
        var furnaces = new HashMap<Integer, Map<Direction, ForgeFurnaces>>();
        for (var block : List.of(ColoniesContent.MINE.get(), ColoniesContent.WAREHOUSE.get(), ColoniesContent.REPAIR_STATION.get(),
                ColoniesContent.FARM.get(), ColoniesContent.LUMBERYARD.get(), ColoniesContent.QUARRY.get(),
                ColoniesContent.FORGE.get(), ColoniesContent.HUSBANDRY.get())) {
            var kind = block.kind();
            for (int level : FacilityBlock.APPEARANCE.getPossibleValues()) {
                if (kind.appearanceForLevel(level) != level) continue;
                var appearance = new Appearance(kind, level);
                var template = kind.structure(level).blocks();
                var parts = chestParts(kind, template);
                result.put(appearance, parts);
                lighting.put(appearance, bakeLamps(event, kind, template));
                bakeBuilding(event, block, level, template);
                if (kind == FacilityKind.FORGE) {
                    furnaces.put(level, bakeForgeFurnaces(event, kind, template));
                }
            }
        }
        chests = Map.copyOf(result);
        lamps = Map.copyOf(lighting);
        forgeFurnaces = Map.copyOf(furnaces);
    }

    private static Map<Direction, Lamps> bakeLamps(ModelEvent.ModifyBakingResult event, FacilityKind kind,
                                                   Map<BlockPos, BlockState> template) {
        var lanterns = template.entrySet().stream().filter(entry -> entry.getValue().getBlock() instanceof LanternBlock)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        var models = new EnumMap<Direction, Lamps>(Direction.class);
        if (!lanterns.isEmpty()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                var rotation = kind.rotation(facing);
                models.put(facing, new Lamps(
                        CapturedMiniatureModels.bakeOverlay(event, lanterns, kind.layout, rotation, 0xFF85817C),
                        CapturedMiniatureModels.bakeOverlay(event, lanterns, kind.layout, rotation)));
            }
        }
        return models;
    }

    private static void bakeBuilding(ModelEvent.ModifyBakingResult event, FacilityBlock block, int level,
                                     Map<BlockPos, BlockState> template) {
        var kind = block.kind();
        for (boolean compact : new boolean[] {false, true}) {
            var variant = block.defaultBlockState().setValue(FacilityBlock.COMPACT, compact).setValue(FacilityBlock.APPEARANCE, level);
            var definition = new CapturedMiniatureModels.Definition(block, kind.layout(compact), FacilityKind.SOURCE_FACING,
                    block.tileX(), block.tileZ(), Blocks.POLISHED_TUFF.defaultBlockState(), kind == FacilityKind.MINE, kind == FacilityKind.FARM);
            java.util.function.Predicate<BlockState> fixed = state -> !(state.getBlock() instanceof LanternBlock)
                    && !(kind == FacilityKind.FORGE && state.is(Blocks.BLAST_FURNACE));
            CapturedMiniatureModels.bake(event, template, definition, variant, compact, fixed);
            if (level == 1 && compact) {
                var ruined = variant.setValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED, true);
                CapturedMiniatureModels.bake(event, kind.ruinedStructure().blocks(), definition, ruined, false, fixed);
            }
        }
    }

    private static Map<Direction, ForgeFurnaces> bakeForgeFurnaces(ModelEvent.ModifyBakingResult event, FacilityKind kind,
                                                                  Map<BlockPos, BlockState> template) {
        var off = template.entrySet().stream().filter(entry -> entry.getValue().is(Blocks.BLAST_FURNACE))
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().setValue(BlockStateProperties.LIT, false)));
        var on = off.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().setValue(BlockStateProperties.LIT, true)));
        var models = new EnumMap<Direction, ForgeFurnaces>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            var rotation = kind.rotation(facing);
            models.put(facing, new ForgeFurnaces(CapturedMiniatureModels.bakeOverlay(event, off, kind.layout, rotation),
                    CapturedMiniatureModels.bakeOverlay(event, on, kind.layout, rotation)));
        }
        return models;
    }

    private static Map<Direction, List<ChestPart>> chestParts(FacilityKind kind, Map<BlockPos, BlockState> template) {
        var directional = new EnumMap<Direction, List<ChestPart>>(Direction.class);
        double halfBlock = CenteredMiniature.SCALE / 2;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            var rotation = kind.rotation(facing);
            var parts = template.entrySet().stream().filter(entry -> entry.getValue().getBlock() instanceof CopperChestBlock)
                    .map(entry -> {
                        var pos = entry.getKey();
                        var state = entry.getValue();
                        var center = kind.layout.position(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, rotation);
                        var material = MiniaturePlacementModels.chestMaterial((CopperChestBlock) state.getBlock());
                        return new ChestPart(center.subtract(halfBlock, 0, halfBlock),
                                rotation.rotate(state.getValue(ChestBlock.FACING)), state.getValue(ChestBlock.TYPE), material,
                                chestLane(kind, pos, state));
                    }).toList();
            directional.put(facing, parts);
        }
        return Collections.unmodifiableMap(directional);
    }

    private static int chestLane(FacilityKind kind, BlockPos pos, BlockState state) {
        if (kind != FacilityKind.WAREHOUSE || pos.getY() != 1 || (pos.getX() != 5 && pos.getX() != 8)) {
            return -1;
        }
        var type = state.getValue(ChestBlock.TYPE);
        boolean atStop = pos.getZ() == 4 || type != ChestType.SINGLE
                && pos.relative(ChestBlock.getConnectedDirection(state)).getZ() == 4;
        return atStop ? pos.getX() == 5 ? 0 : 1 : -1;
    }

    static List<ChestPart> chests(FacilityKind kind, int level, Direction facing) {
        return chests.getOrDefault(new Appearance(kind, level), Map.of()).getOrDefault(facing, List.of());
    }

    static @Nullable BlockStateModelPart lamps(FacilityKind kind, int level, Direction facing, boolean active) {
        var models = lamps.getOrDefault(new Appearance(kind, level), Map.of()).get(facing);
        return models == null ? null : active ? models.on : models.off;
    }

    static @Nullable BlockStateModelPart forgeFurnaces(int level, Direction facing, boolean active) {
        var models = forgeFurnaces.getOrDefault(level, Map.of()).get(facing);
        return models == null ? null : active ? models.on : models.off;
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(net.sprocketgames.clockwork.colonies.DiscoveryFeature.RESIDENT.get(),
                net.minecraft.client.renderer.entity.CopperGolemRenderer::new);
        event.registerBlockEntityRenderer(ColoniesContent.MARKER.get(), WorkplaceRenderer::new);
    }

    private record Appearance(FacilityKind kind, int level) {}

    record ChestPart(Vec3 position, Direction facing, ChestType type, ChestMaterialType material, int storageLane) {
    }

    private record Lamps(BlockStateModelPart off, BlockStateModelPart on) {}
    private record ForgeFurnaces(BlockStateModelPart off, BlockStateModelPart on) {}
}
