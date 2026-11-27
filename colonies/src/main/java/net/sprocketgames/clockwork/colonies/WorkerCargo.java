package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

final class WorkerCargo {
    static final int SLOTS = 4;
    static final int PER_SLOT = 16;
    static final int DELIVERY_THRESHOLD = 12;
    static final WorkerCargo EMPTY = new WorkerCargo(List.of());
    static final Codec<WorkerCargo> CODEC = Codec.withAlternative(Load.CODEC.listOf().xmap(WorkerCargo::new, cargo -> cargo.stacks),
            ItemStack.CODEC.listOf(), legacy -> new WorkerCargo(legacy.stream().map(stack -> new Load(stack, 0)).toList()));

    private final List<Load> stacks;

    private WorkerCargo(List<Load> stacks) {
        int end = stacks.size();
        while (end > 0 && stacks.get(end - 1).stack.isEmpty()) end--;
        this.stacks = List.copyOf(stacks.subList(0, end));
    }

    static WorkerCargo produced(List<ItemStack> stacks) {
        return new WorkerCargo(stacks.stream().map(stack -> new Load(stack, 0)).toList());
    }

    static WorkerCargo legacy(ItemStack stack) {
        // Keep the full legacy stack even if a previously supported item can exceed today's capacity.
        var stacks = new ArrayList<Load>();
        int limit = limit(stack);
        for (int left = stack.getCount(); left > 0; left -= limit) {
            stacks.add(new Load(stack.copyWithCount(Math.min(left, limit)), 0));
        }
        return new WorkerCargo(stacks);
    }

    private Load load(int slot) {
        return slot < stacks.size() ? stacks.get(slot) : Load.EMPTY;
    }

    boolean hasFreeSlot() {
        for (int slot = 0; slot < SLOTS; slot++) {
            if (load(slot).stack.isEmpty()) return true;
        }
        return false;
    }

    boolean isEmpty() { return stacks.isEmpty(); }

    int count() { return stacks.stream().mapToInt(load -> load.stack.getCount()).sum(); }

    int earnedCount() { return stacks.stream().mapToInt(load -> load.stack.getCount() - load.manual).sum(); }

    ItemStack representative() {
        return stacks.stream().map(Load::stack).filter(stack -> !stack.isEmpty()).findFirst()
                .map(ItemStack::copy).orElse(ItemStack.EMPTY);
    }

    List<ItemStack> contents() {
        return stacks.stream().map(Load::stack).filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
    }

    List<ItemStack> menuSlots() {
        return java.util.stream.IntStream.range(0, SLOTS).mapToObj(slot -> load(slot).stack.copy()).toList();
    }

    WorkerCargo edit(List<ItemStack> slots, int replacedSlot) {
        var next = new ArrayList<>(stacks);
        for (int slot = 0; slot < SLOTS; slot++) {
            var before = load(slot);
            var after = slots.get(slot);
            int retained = slot != replacedSlot && ItemStack.isSameItemSameComponents(before.stack, after)
                    ? Math.min(before.stack.getCount(), after.getCount()) : 0;
            int inserted = after.getCount() - retained;
            int removed = before.stack.getCount() - retained;
            put(next, slot, new Load(after.copy(), before.afterRemoving(removed).manual + inserted));
        }
        return new WorkerCargo(next);
    }

    @Nullable WorkerCargo addComplete(ItemStack stack, int quantity) {
        return addComplete(stack, quantity, 0);
    }

    @Nullable WorkerCargo addComplete(ItemStack stack, int quantity, int manual) {
        var next = new ArrayList<>(stacks);
        int remaining = quantity;
        int earned = quantity - manual;
        int limit = limit(stack);
        // Merge first, then use an empty position.
        for (int slot = 0; slot < SLOTS && remaining > 0; slot++) {
            var current = load(slot);
            if (ItemStack.isSameItemSameComponents(current.stack, stack)) {
                int accepted = Math.min(remaining, Math.max(0, limit - current.stack.getCount()));
                put(next, slot, new Load(stack.copyWithCount(current.stack.getCount() + accepted),
                        current.manual + Math.max(0, accepted - earned)));
                remaining -= accepted;
                earned = Math.max(0, earned - accepted);
            }
        }
        for (int slot = 0; slot < SLOTS && remaining > 0; slot++) {
            if (load(slot).stack.isEmpty()) {
                int accepted = Math.min(remaining, limit);
                put(next, slot, new Load(stack.copyWithCount(accepted), Math.max(0, accepted - earned)));
                remaining -= accepted;
                earned = Math.max(0, earned - accepted);
            }
        }
        return remaining == 0 ? new WorkerCargo(next) : null;
    }

    private static void put(List<Load> slots, int slot, Load load) {
        while (slots.size() <= slot) slots.add(Load.EMPTY);
        slots.set(slot, load);
    }

    Pickup collect(WorkerCargo source, int maxItems, WarehouseStock destination) {
        var collected = this;
        var remaining = new ArrayList<Load>();
        int budget = Math.max(0, maxItems - count());
        for (var load : source.stacks) {
            var stack = load.stack;
            int amount = stack.isEmpty() ? 0 : Math.min(Math.min(stack.getCount(), budget), collected.room(stack));
            if (amount > 0) {
                var accepted = stack.copyWithCount(amount);
                amount -= destination.addItem(accepted).getCount();
            }
            var leftover = load.afterRemoving(amount);
            remaining.add(leftover);
            if (amount > 0) {
                collected = java.util.Objects.requireNonNull(collected.addComplete(stack, amount, load.manual - leftover.manual));
                budget -= amount;
            }
        }
        return new Pickup(collected, new WorkerCargo(remaining));
    }

    int room(ItemStack stack) {
        int room = 0;
        int limit = limit(stack);
        for (int slot = 0; slot < SLOTS; slot++) {
            var current = load(slot).stack;
            if (current.isEmpty()) room += limit;
            else if (ItemStack.isSameItemSameComponents(current, stack)) room += Math.max(0, limit - current.getCount());
        }
        return room;
    }

    record Pickup(WorkerCargo collected, WorkerCargo remaining) {}

    boolean canDeposit(SimpleContainer warehouse) {
        return stacks.stream().anyMatch(load -> !load.stack.isEmpty() && warehouse.canAddItem(load.stack));
    }

    WorkerCargo transfer(UnaryOperator<ItemStack> insert) {
        return new WorkerCargo(stacks.stream().map(load -> {
            if (load.stack.isEmpty()) return load;
            int remaining = insert.apply(load.stack.copy()).getCount();
            return load.afterRemoving(load.stack.getCount() - remaining);
        }).toList());
    }

    private static int limit(ItemStack stack) { return Math.min(PER_SLOT, stack.getMaxStackSize()); }

    private record Load(ItemStack stack, int manual) {
        private static final Load EMPTY = new Load(ItemStack.EMPTY, 0);
        private static final Codec<Load> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStack.OPTIONAL_CODEC.fieldOf("item").forGetter(Load::stack),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("manual", 0).forGetter(Load::manual)
        ).apply(instance, (stack, manual) -> new Load(stack, Math.min(stack.getCount(), manual))));

        Load afterRemoving(int amount) {
            int left = stack.getCount() - amount;
            return new Load(stack.copyWithCount(left), Math.min(left, manual));
        }
    }
}
