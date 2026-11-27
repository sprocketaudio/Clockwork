package net.sprocketgames.clockwork.core.townhall;

import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.CoreContent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.ItemStack;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.neoforged.fml.ModList;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.sprocketgames.clockwork.core.building.MiniatureBuildingItem;
import org.jspecify.annotations.Nullable;

public final class TownHallItem extends MiniatureBuildingItem {
    public TownHallItem(TownHallBlock block, Properties properties) {
        super(block, properties, TownHallPlot.APPEARANCE, TownHallPlot.Stage.BELL.sourceFacing,
                TownHallBlock.COMPACT, TownHallBlock.TILE_X, TownHallBlock.TILE_Z, 2);
    }

    @Override
    public String getCreatorModId(HolderLookup.Provider registries, ItemStack stack) {
        return ModList.get().isLoaded("clockwork_colonies") ? "clockwork_colonies" : ClockworkCore.MOD_ID;
    }

    static ItemStack packed(int level) {
        var stack = new ItemStack(CoreContent.TOWN_HALL_ITEM.get());
        if (level > 1) CustomData.update(
                DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("hall_level", level));
        return stack;
    }

    @Override
    protected BlockState placementAppearance(BlockPlaceContext context,
            BlockState state) {
        var tag = context.getItemInHand().get(DataComponents.CUSTOM_DATA);
        int level = tag == null ? 1 : tag.copyTag().getIntOr("hall_level", 1);
        return TownHallBlock.forStage(state, TownHallPlot.Stage.values()[Math.clamp(level, 1, 3) - 1]);
    }

    @Override
    protected CenteredMiniature layout(BlockState state) {
        return TownHallBlock.stage(state).layout(true);
    }

    @Override
    protected @Nullable Predicate<BlockPos> placementTerritory(ServerLevel level, BlockPlaceContext context, Placement placement) {
        return TownHallData.get(level).canFound(level, placement.origin(), SettlementOwner.of(context.getPlayer())) ? pos -> true : null;
    }

    @Override
    protected void placed(ServerLevel level, BlockPlaceContext context, BlockPos origin) {
        if (level.getBlockEntity(origin) instanceof TownHallMarker marker) {
            marker.setOwner(SettlementOwner.of(context.getPlayer()), context.getPlayer().getUUID());
        }
    }
}
