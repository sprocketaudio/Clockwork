package net.sprocketgames.clockwork.core.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import org.jspecify.annotations.Nullable;

/** An unowned miniature carries its salvage table on its origin tile. */
public final class DiscoverySalvage {
    private static final String TABLE = "clockwork_discovery_salvage";

    /** Items reserved for player construction can never be recovered as site loot. */
    public interface ConstructionOnly {}

    private DiscoverySalvage() {}

    public static void mark(BlockEntity marker, Identifier table) {
        marker.getPersistentData().putString(TABLE, table.toString());
        marker.setChanged();
    }

    public static @Nullable Identifier table(@Nullable BlockEntity marker) {
        return marker == null ? null : marker.getPersistentData().getString(TABLE).map(Identifier::parse).orElse(null);
    }

    public static void drop(ServerLevel level, BlockPos pos, Identifier table) {
        var loot = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, table));
        var params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        loot.getRandomItems(params, stack -> {
            if (stack.getItem() instanceof ConstructionOnly) return;
            if (stack.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock() instanceof MiniatureOutline) return;
            Block.popResource(level, pos, stack);
        });
    }
}
