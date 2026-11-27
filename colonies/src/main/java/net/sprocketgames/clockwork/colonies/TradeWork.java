
package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import org.jspecify.annotations.Nullable;

final class TradeWork {
    private TradeWork() {}

    static @Nullable Load plan(ServerLevel level, ColoniesData data, ColoniesData.Facility warehouse, int capacity) {
        var state = data.trade(warehouse.settlement());
        if (state.exports().isEmpty() || state.credits() == Long.MAX_VALUE) {
            data.resetSmallExportWait(warehouse);
            return null;
        }
        var catalog = TradeCatalog.at(level);
        var stock = warehouse.inventory();
        var surplus = new HashMap<Item, Integer>();
        for (int slot = 0; slot < stock.getContainerSize(); slot++) {
            var item = stock.getItem(slot);
            if (!warehouse.warehouseSlotLocked(slot) && eligible(level, state, item)) {
                surplus.merge(item.getItem(), item.getCount(), Integer::sum);
            }
        }
        if (surplus.isEmpty()) {
            data.resetSmallExportWait(warehouse);
            return null;
        }
        surplus.replaceAll((item, count) -> Math.max(0, count - supplyReserve(level, data, warehouse, item)));
        var selected = new LinkedHashMap<Integer, Integer>();
        var cargo = WorkerCargo.EMPTY;
        long credits = 0;
        for (int slot = 0; slot < stock.getContainerSize() && cargo.count() < capacity; slot++) {
            if (warehouse.warehouseSlotLocked(slot)) continue;
            var item = stock.getItem(slot);
            int value = catalog.value(level, item.getItem());
            int count = Math.min(item.getCount(), surplus.getOrDefault(item.getItem(), 0));
            if (count == 0 || value <= 0) continue;
            count = Math.min(count, Math.min(capacity - cargo.count(), cargo.room(item)));
            count = (int) Math.min(count, (Long.MAX_VALUE - state.credits() - credits) / value);
            if (count <= 0) continue;
            var next = cargo.addComplete(item, count, count);
            if (next == null) continue;
            selected.put(slot, count);
            cargo = next;
            surplus.merge(item.getItem(), -count, Integer::sum);
            credits += (long) count * value;
        }
        if (cargo.isEmpty()) {
            data.resetSmallExportWait(warehouse);
            return null;
        }
        boolean ready = cargo.count() >= Math.min(4, capacity) || credits >= 12
                || data.smallExportReady(warehouse, level.getGameTime());
        return ready ? new Load(Map.copyOf(selected), cargo) : null;
    }

    private static int supplyReserve(ServerLevel level, ColoniesData data, ColoniesData.Facility warehouse, Item item) {
        var stack = item.getDefaultInstance();
        for (var producer : data.producers(warehouse.settlement())) {
            if (producer.plot() == null || producer.worker() == null) continue;
            var kind = producer.kind();
            if (kind == FacilityKind.FORGE && (ForgeCatalog.resolve(level, stack).isPresent()
                    || ForgeCatalog.fuelTicks(level, stack) > 0 || WorkplaceSupplies.accepts(level, producer, ForgeCatalog.BLAZE_SLOT, stack))) {
                return WorkplaceSupplies.TOP_UP_BELOW;
            }
            if (ProductionBoost.supports(kind) && stack.is(ProductionBoost.item(kind))
                    || kind == FacilityKind.HUSBANDRY && WorkplaceSupplies.accepts(level, producer, HusbandryWork.FEED, stack)) {
                return WorkplaceSupplies.TOP_UP_BELOW;
            }
            int toolSlot = kind.workplaceToolSlot();
            if (toolSlot >= 0 && WorkplaceSupplies.accepts(level, producer, toolSlot, stack)) {
                return 2;
            }
        }
        if (!data.repairStations(warehouse.settlement()).isEmpty() && RepairStock.isSupply(stack)) {
            return WorkplaceSupplies.TOP_UP_BELOW;
        }
        return 0;
    }

    static long quote(ServerLevel level, ColonyTrade state, WorkerCargo cargo) {
        long total = 0;
        for (var stack : cargo.contents()) {
            if (!eligible(level, state, stack)) return 0;
            total += (long) stack.getCount() * TradeCatalog.at(level).value(level, stack.getItem());
        }
        return total;
    }

    private static boolean eligible(ServerLevel level, ColonyTrade state, ItemStack stack) {
        var catalog = TradeCatalog.at(level);
        return !stack.isEmpty() && state.exports().containsValue(BuiltInRegistries.ITEM.getKey(stack.getItem()))
                && catalog.products(level).contains(stack.getItem()) && catalog.value(level, stack.getItem()) > 0;
    }

    static List<BlockPos> hallStops(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility warehouse) {
        var hall = TownHallData.get(level).settlement(warehouse.settlement());
        if (hall == null || !hall.location().dimension().equals(level.dimension().identifier())) return List.of();
        var origin = hall.location().origin();
        if (!level.isPositionEntityTicking(origin)) return List.of();
        var state = level.getBlockState(origin);
        if (!state.is(CoreContent.TOWN_HALL.get())) return List.of();
        var end = origin;
        for (var pos : TownHallBlock.tiles(origin, state)) end = pos.immutable();
        var stops = new ArrayList<BlockPos>();
        for (int x = origin.getX(); x <= end.getX(); x++) {
            stops.add(new BlockPos(x, origin.getY(), origin.getZ() - 1));
            stops.add(new BlockPos(x, origin.getY(), end.getZ() + 1));
        }
        for (int z = origin.getZ(); z <= end.getZ(); z++) {
            stops.add(new BlockPos(origin.getX() - 1, origin.getY(), z));
            stops.add(new BlockPos(end.getX() + 1, origin.getY(), z));
        }
        return stops.stream().filter(level::isPositionEntityTicking)
                .filter(pos -> hall.contains(pos) && worker.canApproachWaypoint(pos))
                .sorted(Comparator.comparingDouble(pos -> worker.distanceToSqr(Vec3.atBottomCenterOf(pos)))).toList();
    }

    record Load(Map<Integer, Integer> slots, WorkerCargo cargo) {}
}
