package net.sprocketgames.clockwork.core.client;

import java.util.List;
import net.minecraft.client.color.block.BlockTintSources;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class TownHallModel {
    private TownHallModel() {
    }

    @SubscribeEvent
    public static void registerTint(RegisterColorHandlersEvent.BlockTintSources event) {
        event.register(List.of(BlockTintSources.grassBlock(), BlockTintSources.dryFoliage()), CoreContent.TOWN_HALL.get());
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var block = CoreContent.TOWN_HALL.get();
        for (boolean compact : new boolean[] {false, true}) {
            for (var stage : TownHallPlot.Stage.values()) {
                var variant = TownHallBlock.forStage(block.defaultBlockState().setValue(TownHallBlock.COMPACT, compact), stage);
                var particle = Blocks.POLISHED_TUFF;
                var definition = new CapturedMiniatureModels.Definition(block, stage.layout(compact), stage.sourceFacing,
                        TownHallBlock.TILE_X, TownHallBlock.TILE_Z, particle.defaultBlockState(), false);
                var structure = stage.structure().blocks();
                if (compact) {
                    var ruined = variant.setValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED, true);
                    var damaged = stage.ruinedStructure().blocks();
                    if (stage.hangingBell == null || !stage.hasRuinedBell()) CapturedMiniatureModels.bake(event, damaged, definition, ruined, false, state -> true);
                    else CapturedMiniatureModels.bakeVariantWithHangingBell(event, damaged, definition, ruined, stage.hangingBell);
                }
                if (stage.hangingBell == null) {
                    CapturedMiniatureModels.bake(event, structure, definition, variant, compact, state -> true);
                } else {
                    CapturedMiniatureModels.bakeVariantWithHangingBell(event, structure, definition, variant, stage.hangingBell);
                }
            }
        }
    }
}
