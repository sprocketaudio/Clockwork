package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

final class WorkplaceSupplies {
    static final int TOP_UP_BELOW = 32;
    private static final int MIN_BOOST_LOAD = 4;
    static final int ALL_REPAIR_SUPPLIES = (1 << RepairStock.SIZE) - 1;

    private WorkplaceSupplies() {}

    static WorkplaceSupplyWork.@Nullable Stock plan(ServerLevel level, ColoniesData.Facility warehouse,
                                                    ColoniesData.Facility workplace, int capacity, boolean backhaul,
                                                    int repairMask, WorkplaceSupplyWork.@Nullable Stock primary) {
        var kind = workplace.kind();
        var requests = new ArrayList<SlotSupply>();
        var slots = switch (kind) {
            case MINE, QUARRY, FARM, LUMBERYARD -> List.of(kind.workplaceToolSlot(), ProductionBoost.slot(kind));
            case HUSBANDRY -> List.of(HusbandryWork.FEED);
            case FORGE -> List.of(ForgeCatalog.BLAZE_SLOT);
            case REPAIR_STATION -> List.of(RepairStock.GEARS, RepairStock.GREASE);
            case WAREHOUSE -> List.<Integer>of();
        };
        var contents = new ArrayList<ItemStack>();
        var deliverySlots = new ArrayList<SlotSupply>();
        var cargo = WorkerCargo.EMPTY;
        if (primary != null) {
            for (var stack : primary.contents()) {
                contents.add(stack);
                cargo = java.util.Objects.requireNonNull(cargo.addComplete(stack, stack.getCount()));
            }
        }

        for (int slot : slots) {
            if (kind == FacilityKind.REPAIR_STATION && (repairMask & 1 << slot) == 0) continue;
            boolean isTool = slot == kind.workplaceToolSlot();
            var current = workplace.inventory().getItem(slot);
            int threshold = kind == FacilityKind.REPAIR_STATION ? Math.min(TOP_UP_BELOW, (RepairStock.capacity(slot, workplace.level()) + 1) / 2) : TOP_UP_BELOW;
            if (isTool ? !current.isEmpty() : current.getCount() >= threshold) continue;
            for (int source = 0; source < warehouse.inventory().getContainerSize(); source++) {
                var stack = warehouse.inventory().getItem(source);
                if (stack.isEmpty() || !accepts(level, workplace, slot, stack)
                        || contents.stream().anyMatch(cargoStack -> ItemStack.isSameItemSameComponents(cargoStack, stack))
                        || requests.stream().anyMatch(request -> ItemStack.isSameItemSameComponents(request.stack(), stack))) continue;
                int limit = Math.min(capacity, room(workplace, slot, stack));
                if (limit == 0) continue;
                int count = 0;
                for (int next = source; next < warehouse.inventory().getContainerSize() && count < limit; next++) {
                    var available = warehouse.inventory().getItem(next);
                    if (ItemStack.isSameItemSameComponents(available, stack)) count += Math.min(available.getCount(), limit - count);
                }
                if (count > 0) requests.add(new SlotSupply(slot, stack.copyWithCount(count)));
                break;
            }
        }

        if (!backhaul && primary == null && requests.size() == 1 && isBoost(kind, requests.getFirst().slot())
                && requests.getFirst().stack().getCount() < MIN_BOOST_LOAD) return null;
        boolean urgent = primary != null && primary.urgent();
        int[] allocated = new int[requests.size()];
        // Give two requested supplies a share of the load, then fill any unused space.
        for (int pass = 0; pass < 2; pass++) {
            for (int index = 0; index < requests.size() && cargo.count() < capacity; index++) {
                var request = requests.get(index);
                int budget = capacity - cargo.count();
                if (pass == 0) budget = Math.ceilDiv(budget, requests.size() - index);
                int count = Math.min(Math.min(budget, cargo.room(request.stack())), request.stack().getCount() - allocated[index]);
                if (count <= 0) continue;
                cargo = java.util.Objects.requireNonNull(cargo.addComplete(request.stack(), count));
                allocated[index] += count;
            }
        }
        int used = 0;
        boolean boostOnly = primary == null;
        for (int index = 0; index < requests.size(); index++) {
            int count = allocated[index];
            if (count == 0) continue;
            var request = requests.get(index);
            contents.add(request.stack().copyWithCount(count));
            deliverySlots.add(new SlotSupply(request.slot(), request.stack().copyWithCount(1)));
            boolean boost = isBoost(kind, request.slot());
            boostOnly &= boost;
            used += count;
            if (workplace.inventory().getItem(request.slot()).isEmpty() && (!boost || workplace.boostRemaining() == 0)) urgent = true;
        }
        if (contents.isEmpty() || (!backhaul && boostOnly && used < MIN_BOOST_LOAD)) return null;
        return new WorkplaceSupplyWork.Stock(contents, primary == null ? ItemStack.EMPTY : primary.fuel(), deliverySlots, urgent);
    }

    private static boolean isBoost(FacilityKind kind, int slot) {
        return kind != FacilityKind.REPAIR_STATION && slot != kind.workplaceToolSlot();
    }

    static boolean accepts(ServerLevel level, ColoniesData.Facility workplace, int slot, ItemStack stack) {
        var kind = workplace.kind();
        if (kind == FacilityKind.REPAIR_STATION) {
            return slot >= 0 && slot < RepairStock.SIZE && RepairStock.accepts(slot, stack);
        }
        if (kind == FacilityKind.FORGE) return slot == ForgeCatalog.BLAZE_SLOT && stack.is(Items.BLAZE_POWDER);
        if (slot == kind.workplaceToolSlot()) {
            if (!workplace.inventory().getItem(slot).isEmpty()) return false;
            return kind.usesPickaxe() ? MinerWork.acceptsReplacement(level, workplace, stack) : kind.acceptsGrowerTool(stack);
        }
        return ProductionBoost.supports(kind) && slot == ProductionBoost.slot(kind) && stack.is(ProductionBoost.item(kind));
    }

    static ItemStack insert(ServerLevel level, ColoniesData.Facility workplace, int slot, ItemStack stack) {
        if (!accepts(level, workplace, slot, stack)) return stack;
        if (workplace.kind() == FacilityKind.REPAIR_STATION) {
            return stack.copyWithCount(stack.getCount() - RepairStock.insert(workplace.inventory(), slot, stack));
        }
        int moved = Math.min(stack.getCount(), room(workplace, slot, stack));
        if (moved > 0) workplace.inventory().setItem(slot, stack.copyWithCount(workplace.inventory().getItem(slot).getCount() + moved));
        return stack.copyWithCount(stack.getCount() - moved);
    }

    private static int room(ColoniesData.Facility workplace, int slot, ItemStack stack) {
        var current = workplace.inventory().getItem(slot);
        if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) return 0;
        int limit = workplace.kind() == FacilityKind.REPAIR_STATION ? RepairStock.capacity(slot, workplace.level())
                : slot == workplace.kind().workplaceToolSlot() ? 1 : workplace.inventory().getMaxStackSize();
        return Math.max(0, Math.min(limit, stack.getMaxStackSize()) - current.getCount());
    }

    record SlotSupply(int slot, ItemStack stack) {
        static final Codec<SlotSupply> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, ForgeCatalog.BLAZE_SLOT).fieldOf("slot").forGetter(SlotSupply::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(SlotSupply::stack)
        ).apply(instance, SlotSupply::new));
    }
}
