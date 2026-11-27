package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

final class MineSettings {
    static final int FIRST_MACHINE_SLOT = 2;
    static final int INVENTORY_SIZE = FIRST_MACHINE_SLOT + WorkplaceProgress.MAX_LEVEL;

    private @Nullable MineCatalog catalog;
    private long inventoryRevision = -1;
    private int cachedLevel;
    private List<Item> installed = List.of();
    private List<MineCatalog.Material> materials = List.of();

    List<MineCatalog.Material> available(MineCatalog current, Container inventory, long revision, int level) {
        if (catalog != current || inventoryRevision != revision || cachedLevel != level) {
            var machines = new ArrayList<Item>(level);
            for (int slot = FIRST_MACHINE_SLOT; slot < FIRST_MACHINE_SLOT + level; slot++) {
                var stack = inventory.getItem(slot);
                if (!stack.isEmpty()) {
                    machines.add(stack.getItem());
                }
            }
            if (catalog != current || !installed.equals(machines)) {
                installed = List.copyOf(machines);
                materials = current.resolve(installed);
                catalog = current;
            }
            inventoryRevision = revision;
            cachedLevel = level;
        }
        return materials;
    }

    static @Nullable Item chooseMixed(List<MineCatalog.Material> pool, ItemStack tool, RandomSource random) {
        var eligible = pool.stream().filter(material -> material.canHarvest(tool)).toList();
        int weight = eligible.stream().mapToInt(MineCatalog.Material::weight).sum();
        if (weight > 0) {
            int roll = random.nextInt(weight);
            for (var material : eligible) {
                roll -= material.weight();
                if (roll < 0) {
                    return material.item();
                }
            }
        }
        return null;
    }
}
