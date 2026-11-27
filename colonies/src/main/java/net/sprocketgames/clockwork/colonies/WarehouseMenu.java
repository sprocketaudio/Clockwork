package net.sprocketgames.clockwork.colonies;

import java.util.function.Predicate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import org.jspecify.annotations.Nullable;

public final class WarehouseMenu extends AbstractContainerMenu implements FacilityName.Menu {
    private static final int STORAGE_SLOTS = FacilityKind.WAREHOUSE.inventorySize;
    private final DataSlot lowLocks = DataSlot.standalone();
    private final DataSlot highLocks = DataSlot.standalone();
    private final Predicate<Player> valid;
    private final FacilityName facilityName;
    private final @Nullable ServerPlayer owner;
    private final @Nullable BlockPos tile;
    private final ColoniesData.@Nullable Facility facility;
    private @Nullable WarehouseView view;
    private long observedRevision = -1;
    private long nextRosterCheck;
    private int revision;

    WarehouseMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(FacilityKind.WAREHOUSE.inventorySize), player -> true, null, null, null);
    }

    private WarehouseMenu(int id, Inventory inventory, Container storage, Predicate<Player> valid,
                          @Nullable ServerPlayer owner, @Nullable BlockPos tile, ColoniesData.@Nullable Facility facility) {
        super(ColoniesContent.WAREHOUSE_MENU.get(), id);
        checkContainerSize(storage, STORAGE_SLOTS);
        for (int index = 0; index < STORAGE_SLOTS; index++) {
            final int slot = index;
            addSlot(new Slot(storage, slot, 8 + slot % 9 * 18, 18 + slot / 9 * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return WarehouseStock.allows(storageSlotReservation(slot), stack);
                }
            });
        }
        addStandardInventorySlots(inventory, 8, 85);
        this.valid = valid;
        facilityName = new FacilityName(owner, tile, facility);
        this.owner = owner;
        this.tile = tile;
        this.facility = facility;
        syncLocks();
        addDataSlot(lowLocks);
        addDataSlot(highLocks);
    }

    static void open(ServerPlayer player, BlockPos tile, ColoniesData.Facility facility) {
        var level = player.level();
        var plot = facility.plot();
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new WarehouseMenu(id, inventory, facility.inventory(),
                current -> facility.plot() == plot && level.hasChunkAt(tile) && current.isWithinBlockInteractionRange(tile, 0)
                        && FacilityBlock.canAccessMenu(level, current, tile, facility)
                        && FacilityBlock.find(level, tile, level.getBlockState(tile)) == facility,
                player, tile, facility),
                facility.defaultName()));
    }

    @Override
    public boolean stillValid(Player player) {
        return valid.test(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = getSlot(slotIndex);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        var stack = slot.getItem();
        var original = stack.copy();
        boolean moved = isStorageSlot(slotIndex) ? moveItemStackTo(stack, STORAGE_SLOTS, slots.size(), true)
                : moveItemStackTo(stack, 0, STORAGE_SLOTS, false);
        if (!moved) return ItemStack.EMPTY;

        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    public @Nullable WarehouseView view() {
        return view;
    }

    @Override
    public FacilityName facilityName() {
        return facilityName;
    }

    public void accept(WarehouseView view) {
        this.view = view;
    }

    public static boolean isStorageSlot(int slot) {
        return slot >= 0 && slot < STORAGE_SLOTS;
    }

    public static int lockButton(int slot, boolean lock) {
        return (slot << 1) | (lock ? 1 : 0);
    }

    public boolean storageSlotLocked(int slot) {
        int mask = (highLocks.get() << 16) | (lowLocks.get() & 0xffff);
        return isStorageSlot(slot) && (mask & (1 << slot)) != 0;
    }

    public @Nullable Identifier storageSlotReservation(int slot) {
        if (facility != null) return facility.warehouseReservations().get(slot);
        return view == null ? null : view.reservations().get(slot);
    }

    private void syncLocks() {
        if (facility != null) {
            int mask = facility.lockedSlots();
            lowLocks.set((short) mask);
            highLocks.set(mask >>> 16);
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        int slot = button >>> 1;
        if (owner == null || tile == null || facility == null || owner != player || owner.containerMenu != this
                || !isStorageSlot(slot) || !stillValid(player)
                || !ClaimAccess.canEdit(owner.level(), owner, InteractionHand.MAIN_HAND, tile)) {
            return false;
        }
        facility.setWarehouseSlotLocked(slot, (button & 1) != 0);
        broadcastChanges();
        return true;
    }

    @Override
    public void broadcastChanges() {
        syncLocks();
        super.broadcastChanges();
        facilityName.sync(this);
        if (owner == null || tile == null || facility == null || !stillValid(owner)) {
            return;
        }
        var level = owner.level();
        var data = ColoniesData.get(level);
        var progress = MineCatalog.get(level.getServer()).upgrades(FacilityKind.WAREHOUSE).view(facility.progress());
        boolean changed = observedRevision != data.workplaceRevision() || view == null || view.progress().level() != progress.level();
        boolean refreshRoster = changed || level.getGameTime() >= nextRosterCheck;
        var reservations = facility.warehouseReservations();
        if (!refreshRoster && view.progress().equals(progress) && view.reservations().equals(reservations)) {
            return;
        }
        boolean recovery = changed ? data.hasRecovery(facility) : view.recovery();
        var haulers = !refreshRoster ? view.haulers() : IntStream.range(0, progress.level()).mapToObj(slot -> Optional.ofNullable(facility.hauler(slot)).map(id -> {
            var entity = level.getEntity(id);
            return entity == null ? Component.translatable("clockwork_colonies.ui.warehouse_away") : entity.getDisplayName();
        })).toList();
        List<WorkplaceView.Candidate> candidates = !refreshRoster ? view.candidates() : haulers.stream().anyMatch(Optional::isEmpty)
                ? WorkerRoster.available(level, data, facility, tile) : List.of();
        if (refreshRoster) {
            nextRosterCheck = level.getGameTime() + 20;
        }
        observedRevision = data.workplaceRevision();
        if (changed) {
            revision++;
        }
        var next = new WarehouseView(revision, progress, haulers, candidates, recovery, reservations);
        if (!Objects.equals(next, view)) {
            view = next;
            if (!owner.isFakePlayer()) {
                PacketDistributor.sendToPlayer(owner, new WarehouseView.Update(containerId, view));
            }
        }
    }

    public boolean change(Player player, int shownRevision, int position, Optional<UUID> worker) {
        if (owner != player || owner == null || tile == null || facility == null || owner.containerMenu != this
                || !stillValid(player) || !ClaimAccess.canEdit(owner.level(), owner, InteractionHand.MAIN_HAND, tile)) {
            return false;
        }
        var level = owner.level();
        var data = ColoniesData.get(level);
        if (view == null || view.revision() != shownRevision || observedRevision != data.workplaceRevision()
                || view.progress().level() != facility.level()) {
            broadcastChanges();
            return false;
        }
        boolean result;
        if (position == -1 && worker.isEmpty() && view.recovery() && data.hasRecovery(facility)) {
            data.recover(facility, player.getInventory());
            result = true;
        } else if (position < 0 || position >= facility.level()) {
            result = false;
        } else if (worker.isEmpty()) {
            result = data.releaseHauler(level, facility, position);
        } else {
            UUID id = worker.orElseThrow();
            result = false;
            if (view.candidates().stream().anyMatch(candidate -> candidate.id().equals(id))
                    && level.getEntity(id) instanceof MiniatureGolem golem
                    && WorkerRoster.eligible(level, data, facility, tile, golem) && data.assignHauler(facility, position, id)) {
                ColonyAchievements.assigned(owner, facility, golem);
                TownHallAdvancement.recheck(level, facility.settlement());
                result = true;
            }
        }
        broadcastChanges();
        return result;
    }
}
