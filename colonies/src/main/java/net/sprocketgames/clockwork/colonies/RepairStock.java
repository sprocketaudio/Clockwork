package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

final class RepairStock extends SimpleContainer {
    static final int GEARS = 0;
    static final int GREASE = 1;
    static final int SIZE = 2;
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue GEAR_CAPACITY;
    private static final ModConfigSpec.IntValue GREASE_CAPACITY;

    static {
        var builder = new ModConfigSpec.Builder();
        GEAR_CAPACITY = builder.defineInRange("gearAssemblySlotCapacity", 64, 1, 64);
        GREASE_CAPACITY = builder.defineInRange("mechanicalGreaseSlotCapacity", 64, 1, 64);
        SPEC = builder.build();
    }

    private final List<ItemStack> overflow = new ArrayList<>();
    private final Runnable changed;
    private final IntSupplier level;
    private boolean replenishing;

    RepairStock(List<ItemStack> saved, IntSupplier level, Runnable changed) {
        super(SIZE);
        this.level = level;
        this.changed = changed;
        for (var stack : saved) {
            if (!stack.isEmpty()) {
                overflow.add(stack.copy());
            }
        }
        replenish();
    }

    static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "clockwork-repair-station-server.toml");
    }

    static boolean accepts(int slot, ItemStack stack) {
        return stack.is(slot == GEARS ? ColoniesContent.GEAR_ASSEMBLY.get() : ColoniesContent.LUBRICANT.get());
    }

    static boolean isSupply(ItemStack stack) {
        return accepts(GEARS, stack) || accepts(GREASE, stack);
    }

    static int capacity(int slot, int level) {
        var setting = slot == GEARS ? GEAR_CAPACITY : GREASE_CAPACITY;
        int limit = SPEC.isLoaded() ? setting.get() : setting.getDefault();
        return Math.min(limit, levelCapacity(level));
    }

    static int levelCapacity(int level) {
        return 16 << (level - 1);
    }

    boolean fitsAtLevel(int target) {
        return getItem(GEARS).getCount() <= capacity(GEARS, target)
                && getItem(GREASE).getCount() <= capacity(GREASE, target);
    }

    static void stock(Container inventory, ItemStack stack, ServerPlayer player) {
        int slot = accepts(GEARS, stack) ? GEARS : GREASE;
        int moved = insert(inventory, slot, stack);
        stack.consume(moved, player);
    }

    static int insert(Container stock, int slot, ItemStack supply) {
        if (!(stock instanceof RepairStock station) || !accepts(slot, supply)) return 0;
        var present = station.getItem(slot);
        if (!present.isEmpty() && !ItemStack.isSameItemSameComponents(present, supply)) {
            return 0;
        }
        int room = Math.min(capacity(slot, station.level.getAsInt()), supply.getMaxStackSize()) - present.getCount();
        int moved = Math.clamp(room, 0, supply.getCount());
        if (moved > 0) {
            stock.setItem(slot, supply.copyWithCount(present.getCount() + moved));
        }
        return moved;
    }

    @Override
    public void setChanged() {
        if (!replenishing) {
            replenish();
            changed.run();
        }
        super.setChanged();
    }

    private void replenish() {
        if (overflow.isEmpty()) {
            return;
        }
        // Old stations may contain multiple stacks per type. Keep excess stock until a slot has room.
        replenishing = true;
        try {
            var contents = overflow.iterator();
            while (contents.hasNext()) {
                var supply = contents.next();
                if (isSupply(supply)) {
                    int slot = accepts(GEARS, supply) ? GEARS : GREASE;
                    supply.shrink(insert(this, slot, supply));
                    if (supply.isEmpty()) {
                        contents.remove();
                    }
                }
            }
        } finally {
            replenishing = false;
        }
    }

    void appendOverflow(List<ItemStack> saved) {
        overflow.forEach(stack -> saved.add(stack.copy()));
    }
}
