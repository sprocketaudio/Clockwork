
package net.sprocketgames.clockwork.colonies;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallOptions;
import org.jspecify.annotations.Nullable;

final class ColonyTradeOptions implements TownHallOptions.Extension {
    @Override
    public Optional<TownHallOptions.View> view(ServerPlayer player, BlockPos origin) {
        var hall = hall(player, origin);
        if (hall == null) return Optional.empty();
        var level = player.level();
        var data = ColoniesData.get(level);
        var settings = data.trade(hall.id());
        var records = GolemRecords.get(level);
        var balance = text("balance", settings.credits());
        return Optional.of(new TownHallOptions.View(balance, hall.territory(),
                records.admittedCount(hall.id()), hall.workerCapacity(), workforce(level, hall, data, records), List.of(
                new TownHallOptions.Choice(text("title"), Component.empty(), Component.empty(), text("open_help"), true),
                choice(player, hall, settings, true), choice(player, hall, settings, false))));
    }

    private static TownHallOptions.Workforce workforce(net.minecraft.server.level.ServerLevel level, TownHallData.Settlement hall,
                                                         ColoniesData data, GolemRecords records) {
        int working = 0;
        int idle = 0;
        int unavailable = 0;
        for (var worker : records.colonyMembers(hall.id())) {
            if (!records.canStaff(worker.id(), hall.id())) {
                unavailable++;
                continue;
            }
            var workplace = data.assignment(worker.id());
            if (workplace != null && ProducerWork.withinTerritory(level, workplace, hall)
                    && level.getEntity(worker.id()) instanceof MiniatureGolem golem
                    && ProducerWork.active(level, data, golem, workplace)) {
                working++;
            } else {
                idle++;
            }
        }
        return new TownHallOptions.Workforce(working, idle, unavailable);
    }

    @Override
    public boolean invoke(ServerPlayer player, BlockPos origin, int action) {
        var hall = hall(player, origin);
        if (hall == null) return false;
        if (action == 0) {
            TradeMenu.open(player, origin, hall.id());
            return true;
        }
        boolean territory = action == 1;
        var level = player.level();
        var data = ColoniesData.get(level);
        var settings = data.trade(hall.id());
        if (!choice(player, hall, settings, territory).allowed()) return false;
        int step = territory ? TradeSettings.TERRITORY_STEP : TradeSettings.WORKERS_STEP;
        int current = territory ? hall.territory() : hall.workerCapacity();
        int limit = territory ? TradeSettings.maxTerritory() : TradeSettings.maxWorkers();
        int added = Math.min(step, limit - current);
        data.setTrade(hall.id(), settings.buy(TradeSettings.cost(territory, settings), territory ? added : 0, territory ? 0 : added));
        TownHallData.get(level).refreshExpansion(level, hall.id());
        return true;
    }

    private static TownHallOptions.Choice choice(ServerPlayer player, TownHallData.Settlement hall, ColonyTrade settings, boolean territory) {
        int current = territory ? hall.territory() : hall.workerCapacity();
        int initial = territory ? TownHallData.baseTerritory(TownHallData.MAX_LEVEL) + settings.territoryBonus()
                : 12 + settings.workerBonus();
        int step = territory ? TradeSettings.TERRITORY_STEP : TradeSettings.WORKERS_STEP;
        int limit = territory ? TradeSettings.maxTerritory() : TradeSettings.maxWorkers();
        int next = Math.min(limit, Math.max(current, initial) + step);
        long cost = TradeSettings.cost(territory, settings);
        boolean atLimit = next <= Math.max(current, initial);
        var preview = atLimit ? text("at_limit") : text(territory ? "territory_quote" : "worker_quote", next);
        var price = atLimit ? Component.empty() : text("short_price", cost);
        String reason = hall.level() < TownHallData.MAX_LEVEL ? "needs_level"
                : next <= current ? "reached_limit"
                : territory && !TownHallData.get(player.level()).canExpand(player.level(), hall, next) ? "blocked_expansion"
                : settings.credits() < cost ? "shortfall"
                : null;
        var help = reason == null ? text(territory ? "territory_help" : "worker_help").append(Component.literal("\n")).append(text("cost", cost))
                : text(reason, Math.max(0L, cost - settings.credits()));
        return new TownHallOptions.Choice(text(territory ? "expand_territory" : "increase_workers"), preview, price, help, reason == null);
    }

    static TownHallData.@Nullable Settlement hall(ServerPlayer player, BlockPos origin) {
        var level = player.level();
        var hall = TownHallData.get(level).at(level, origin);
        return hall != null && level.hasChunkAt(origin) && level.getBlockState(origin).is(CoreContent.TOWN_HALL.get())
                && !player.isSpectator() && hall.owner().equals(SettlementOwner.of(player))
                && player.isWithinBlockInteractionRange(origin, 2) && ClaimAccess.canEdit(level, player, InteractionHand.MAIN_HAND, origin)
                ? hall : null;
    }

    static net.minecraft.network.chat.MutableComponent text(String key, Object... args) {
        return Component.translatable("clockwork_colonies.trade." + key, args);
    }
}
