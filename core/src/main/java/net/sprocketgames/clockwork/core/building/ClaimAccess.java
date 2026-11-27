package net.sprocketgames.clockwork.core.building;

import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

public final class ClaimAccess {
    private ClaimAccess() {
    }

    public static boolean canEdit(ServerLevel level, Player player, InteractionHand hand, BlockPos pos) {
        return level.mayInteract(player, pos) && (!ModList.get().isLoaded("ftbchunks") || Ftb.canEdit(player, hand, pos));
    }

    private static final class Ftb {
        private static boolean canEdit(Player player, InteractionHand hand, BlockPos pos) {
            var api = FTBChunksAPI.api();
            return !api.isManagerLoaded() || !api.getManager().shouldPreventInteraction(player, hand, pos, Protection.EDIT_BLOCK, null);
        }
    }
}
