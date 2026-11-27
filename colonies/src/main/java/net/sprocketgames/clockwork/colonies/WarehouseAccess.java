package net.sprocketgames.clockwork.colonies;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class WarehouseAccess implements ResourceHandler<ItemResource> {
    private final ServerLevel level;
    private final ColoniesData.Facility facility;
    private final BlockPos origin;
    private final ResourceHandler<ItemResource> storage;

    WarehouseAccess(ServerLevel level, ColoniesData.Facility facility, BlockPos origin) {
        this.level = level;
        this.facility = facility;
        this.origin = origin;
        storage = VanillaContainerWrapper.of(facility.inventory());
    }

    private boolean attached() {
        return level.hasChunkAt(origin) && FacilityBlock.find(level, origin, level.getBlockState(origin)) == facility;
    }

    private boolean locked(int index) {
        return facility.warehouseSlotLocked(Objects.checkIndex(index, size()));
    }

    @Override
    public int size() {
        return storage.size();
    }

    @Override
    public ItemResource getResource(int index) {
        return locked(index) ? ItemResource.EMPTY : storage.getResource(index);
    }

    @Override
    public long getAmountAsLong(int index) {
        return locked(index) ? 0 : storage.getAmountAsLong(index);
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        if (!locked(index)) return storage.getCapacityAsLong(index, resource);
        // Extraction hides the stack, so expose only remaining insertion space for a locked slot.
        var current = storage.getResource(index);
        var attempted = resource.isEmpty() ? current : resource;
        if (!current.isEmpty() && !current.equals(attempted)) return 0;
        return Math.max(0, storage.getCapacityAsLong(index, attempted) - storage.getAmountAsLong(index));
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return storage.isValid(index, resource);
    }

    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        return attached() ? storage.insert(index, resource, amount, transaction) : 0;
    }

    @Override
    public int insert(ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (!attached()) return 0;
        int inserted = 0;
        var reserved = facility.warehouseReservations();
        for (int index = 0; index < size() && inserted < amount; index++) {
            if (reserved.containsKey(index)) {
                inserted += storage.insert(index, resource, amount - inserted, transaction);
            }
        }
        for (int index = 0; index < size() && inserted < amount; index++) {
            if (!reserved.containsKey(index)) {
                inserted += storage.insert(index, resource, amount - inserted, transaction);
            }
        }
        return inserted;
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        return !locked(index) && attached() ? storage.extract(index, resource, amount, transaction) : 0;
    }
}
