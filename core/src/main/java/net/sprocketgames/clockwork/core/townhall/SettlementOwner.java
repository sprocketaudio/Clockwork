package net.sprocketgames.clockwork.core.townhall;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

public final class SettlementOwner {
    private SettlementOwner() {
    }

    public static UUID of(Player player) {
        return ModList.get().isLoaded("ftbteams") ? Ftb.resolve(player.getUUID()) : player.getUUID();
    }

    private static final class Ftb {
        private static UUID resolve(UUID player) {
            var api = FTBTeamsAPI.api();
            return api.isManagerLoaded() ? api.getManager().getTeamForPlayerID(player)
                    .filter(Team::isPartyTeam).map(Team::getTeamId).orElse(player) : player;
        }
    }
}
