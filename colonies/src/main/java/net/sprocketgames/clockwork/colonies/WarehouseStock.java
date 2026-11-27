package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

final class WarehouseStock extends SimpleContainer {
    static final int SLOTS = FacilityKind.WAREHOUSE.inventorySize;
    static final Codec<Map<Integer, Identifier>> RESERVATIONS = Reservation.CODEC.listOf().xmap(entries -> {
        var items = new HashMap<Integer, Identifier>();
        for (var entry : entries) items.put(entry.slot(), entry.item());
        return Map.copyOf(items);
    }, items -> items.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .map(entry -> new Reservation(entry.getKey(), entry.getValue())).toList());

    private final Runnable changed;
    private Map<Integer, Identifier> reserved;
    private int awaitingItem;

    WarehouseStock(ItemStack[] contents, int locks, Map<Integer, Identifier> saved, Runnable changed) {
        super(contents);
        this.changed = changed;
        awaitingItem = locks;
        var items = new HashMap<Integer, Identifier>();
        saved.forEach((slot, item) -> {
            int bit = 1 << slot;
            if ((locks & bit) != 0) {
                items.put(slot, item);
                awaitingItem &= ~bit;
            }
        });
        reserved = Map.copyOf(items);
        rememberFirstItems();
    }

    WarehouseStock copyForDelivery() {
        var contents = getItems().stream().map(ItemStack::copy).toArray(ItemStack[]::new);
        int locks = awaitingItem;
        for (int slot : reserved.keySet()) locks |= 1 << slot;
        return new WarehouseStock(contents, locks, reserved, () -> {});
    }

    Map<Integer, Identifier> reservations() {
        return reserved;
    }

    void reserve(int slot, boolean lock) {
        int bit = 1 << slot;
        if (lock) {
            awaitingItem |= bit;
            rememberFirstItems();
        } else {
            awaitingItem &= ~bit;
            if (reserved.containsKey(slot)) {
                var items = new HashMap<>(reserved);
                items.remove(slot);
                reserved = Map.copyOf(items);
            }
        }
    }

    private void rememberFirstItems() {
        Map<Integer, Identifier> items = null;
        for (int pending = awaitingItem; pending != 0; pending &= pending - 1) {
            int slot = Integer.numberOfTrailingZeros(pending);
            var stack = getItem(slot);
            if (!stack.isEmpty()) {
                if (items == null) items = new HashMap<>(reserved);
                items.put(slot, itemId(stack));
                awaitingItem &= ~(1 << slot);
            }
        }
        if (items != null) reserved = Map.copyOf(items);
    }

    static boolean allows(@Nullable Identifier reserved, ItemStack stack) {
        return reserved == null || stack.isEmpty() || reserved.equals(itemId(stack));
    }

    private static Identifier itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return allows(reserved.get(slot), stack);
    }

    @Override
    public boolean canAddItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (room(slot, stack) > 0) return true;
        }
        return false;
    }

    @Override
    public ItemStack addItem(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var remaining = stack.copy();
        fill(remaining, true, false);
        fill(remaining, false, false);
        fill(remaining, false, true);
        return remaining.isEmpty() ? ItemStack.EMPTY : remaining;
    }

    private void fill(ItemStack remaining, boolean reservedOnly, boolean allowEmpty) {
        for (int slot = 0; slot < SLOTS && !remaining.isEmpty(); slot++) {
            if (reserved.containsKey(slot) != reservedOnly || !reservedOnly && getItem(slot).isEmpty() != allowEmpty) continue;
            int count = Math.min(remaining.getCount(), room(slot, remaining));
            if (count > 0) {
                setItem(slot, remaining.copyWithCount(getItem(slot).getCount() + count));
                remaining.shrink(count);
            }
        }
    }

    private int room(int slot, ItemStack stack) {
        var current = getItem(slot);
        if (!canPlaceItem(slot, stack) || !current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) {
            return 0;
        }
        return Math.max(0, getMaxStackSize(stack) - current.getCount());
    }

    @Override
    public void setChanged() {
        // The automation wrapper calls this on commit, so a simulated or aborted insertion leaves no filter.
        rememberFirstItems();
        super.setChanged();
        changed.run();
    }

    private record Reservation(int slot, Identifier item) {
        private static final Codec<Reservation> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, SLOTS - 1).fieldOf("slot").forGetter(Reservation::slot),
                Identifier.CODEC.fieldOf("item").forGetter(Reservation::item)
        ).apply(instance, Reservation::new));
    }
}
