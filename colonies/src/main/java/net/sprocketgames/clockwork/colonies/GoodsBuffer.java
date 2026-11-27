package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Finished goods are limited by item count, regardless of the number of distinct stacks. */
final class GoodsBuffer {
    static final int CAPACITY = 64;
    static final GoodsBuffer EMPTY = new GoodsBuffer(List.of());

    private final List<ItemStack> stacks;
    private final int count;

    GoodsBuffer(List<ItemStack> stacks) {
        this.stacks = stacks.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
        count = this.stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    int count() { return count; }

    List<ItemStack> contents() {
        return stacks.stream().map(ItemStack::copy).toList();
    }

    @Nullable GoodsBuffer add(List<ItemStack> outputs) {
        int added = outputs.stream().mapToInt(ItemStack::getCount).sum();
        if (added <= 0 || added > CAPACITY - count) {
            return null;
        }
        var result = new ArrayList<>(contents());
        for (var output : outputs) {
            int remaining = output.getCount();
            int limit = output.getMaxStackSize();
            for (var stack : result) {
                if (remaining > 0 && ItemStack.isSameItemSameComponents(stack, output)) {
                    int accepted = Math.min(remaining, limit - stack.getCount());
                    stack.grow(accepted);
                    remaining -= accepted;
                }
            }
            while (remaining > 0) {
                int accepted = Math.min(remaining, limit);
                result.add(output.copyWithCount(accepted));
                remaining -= accepted;
            }
        }
        return new GoodsBuffer(result);
    }

    boolean canDeposit(WarehouseStock warehouse) {
        return stacks.stream().anyMatch(warehouse::canAddItem);
    }

    ItemStack stack(int index) {
        return index >= 0 && index < stacks.size() ? stacks.get(index).copy() : ItemStack.EMPTY;
    }

    GoodsBuffer remove(int index, int count) {
        var result = contents();
        result.get(index).shrink(count);
        return new GoodsBuffer(result);
    }

    WorkerCargo.Pickup collect(WorkerCargo cargo, int capacity, WarehouseStock warehouse) {
        return cargo.collect(WorkerCargo.produced(stacks), capacity, warehouse);
    }
}
