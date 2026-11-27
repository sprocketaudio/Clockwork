package net.sprocketgames.clockwork.core.townhall;

import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

public final class TownHallProtection {
    private TownHallProtection() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void checkBreak(BreakBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().is(CoreContent.TOWN_HALL.get())) {
            var origin = TownHallBlock.origin(event.getPos(), event.getState());
            var settlement = TownHallData.get(level).at(level, origin);
            if (settlement != null && !settlement.owner().equals(SettlementOwner.of(event.getPlayer()))) {
                event.setCanceled(true);
                event.setNotifyClient(true);
                return;
            }
            for (var tile : TownHallBlock.tiles(origin, event.getState())) {
                if (!ClaimAccess.canEdit(level, event.getPlayer(), InteractionHand.MAIN_HAND, tile)) {
                    event.setCanceled(true);
                    event.setNotifyClient(true);
                    return;
                }
            }
        }
    }

    @SubscribeEvent
    public static void clearRemovedTiles(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            TownHallData.get(level).clearRemovedTiles(level, chunk);
        }
    }
}
