package net.sprocketgames.clockwork.colonies;

import net.sprocketgames.clockwork.core.building.MiniatureBuildingItem;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public final class FacilityItem extends MiniatureBuildingItem {
    private final FacilityBlock facilityBlock;

    FacilityItem(FacilityBlock block, Properties properties) {
        super(block, properties, block.kind().layout, FacilityKind.SOURCE_FACING,
                FacilityBlock.COMPACT, block.tileX(), block.tileZ(), block.kind().clearanceHeight);
        facilityBlock = block;
    }

    @Override
    protected @Nullable Predicate<BlockPos> placementTerritory(ServerLevel level, BlockPlaceContext context, Placement placement) {
        var settlement = TownHallData.get(level).forOwner(SettlementOwner.of(context.getPlayer()));
        if (settlement == null || !settlement.location().dimension().equals(level.dimension().identifier())) {
            return null;
        }
        var id = readId(context.getItemInHand());
        if (id != null) {
            var existing = ColoniesData.get(level).facility(id);
            if (existing == null || existing.plot() != null || existing.kind() != facilityBlock.kind()
                    || !existing.settlement().equals(settlement.id())) {
                return null;
            }
        }
        return settlement::contains;
    }

    @Override
    protected BlockState placementAppearance(BlockPlaceContext context, BlockState state) {
        var item = context.getItemInHand();
        var custom = item.get(DataComponents.CUSTOM_DATA);
        if (custom == null) return state;
        var tag = custom.copyTag();
        int appearance = tag.getIntOr("workplace_level", tag.getIntOr("appearance", 1));
        if (context.getLevel() instanceof ServerLevel server) {
            var id = readId(item);
            var facility = id == null ? null : ColoniesData.get(server).facility(id);
            appearance = facility == null ? 1 : facility.progress().level();
        }
        return state.setValue(FacilityBlock.APPEARANCE, facilityBlock.kind().appearanceForLevel(appearance));
    }

    @Override
    protected void placed(ServerLevel level, BlockPlaceContext context, BlockPos origin) {
        if (level.getBlockEntity(origin) instanceof FacilityMarker marker) {
            var settlement = TownHallData.get(level).forOwner(SettlementOwner.of(context.getPlayer()));
            marker.prepare(settlement.id(), readId(context.getItemInHand()));
        }
    }

    static ItemStack packed(FacilityBlock block, ColoniesData.Facility facility) {
        var item = new ItemStack(block);
        var tag = new CompoundTag();
        tag.store("workplace", UUIDUtil.CODEC, facility.id());
        tag.putInt("workplace_level", facility.progress().level());
        item.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (facility.hasDistinctName()) {
            item.set(DataComponents.CUSTOM_NAME, facility.displayName());
        }
        return item;
    }

    private static @Nullable UUID readId(ItemStack item) {
        var data = item.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : data.copyTag().read("workplace", UUIDUtil.CODEC).orElse(null);
    }
}
