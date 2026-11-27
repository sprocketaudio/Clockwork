package net.sprocketgames.clockwork.colonies;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

public final class RepairStationMenu extends AbstractContainerMenu implements FacilityName.Menu {
    public static final int SUPPLY_SLOTS = FacilityKind.REPAIR_STATION.inventorySize;
    public static final int INVENTORY_X = 16;
    public static final int INVENTORY_Y = 151;
    private static final int SUPPLY_Y = 97;
    private final Predicate<Player> valid;
    private final FacilityName facilityName;
    private final ColoniesData.@Nullable Facility facility;
    private final @Nullable ServerPlayer owner;
    private final DataSlot[] stockLimits = {DataSlot.standalone(), DataSlot.standalone()};
    private WorkplaceProgressView progress = new WorkplaceProgressView(1, 0, WorkplaceUpgrades.Thresholds.REPAIR_STATION.levelTwo());

    RepairStationMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SUPPLY_SLOTS), player -> true, null, null, null);
    }

    private RepairStationMenu(int id, Inventory inventory, Container stock, Predicate<Player> valid,
                              @Nullable ServerPlayer owner, @Nullable BlockPos tile, ColoniesData.@Nullable Facility facility) {
        super(ColoniesContent.REPAIR_STATION_MENU.get(), id);
        this.valid = valid;
        this.facility = facility;
        this.owner = owner;
        facilityName = new FacilityName(owner, tile, facility);
        for (int index = 0; index < SUPPLY_SLOTS; index++) {
            stockLimits[index].set(RepairStock.capacity(index, WorkplaceProgress.MAX_LEVEL));
            addDataSlot(stockLimits[index]);
            int x = index == RepairStock.GEARS ? 46 : 130;
            addSlot(new Slot(stock, index, x, SUPPLY_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return RepairStock.accepts(getContainerSlot(), stack);
                }

                @Override
                public int getMaxStackSize() {
                    return capacity(getContainerSlot());
                }
            });
        }
        addStandardInventorySlots(inventory, INVENTORY_X, INVENTORY_Y);
    }

    static void open(ServerPlayer player, BlockPos tile, ColoniesData.Facility facility) {
        var level = player.level();
        var plot = facility.plot();
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new RepairStationMenu(id, inventory, facility.inventory(),
                current -> current == player && facility.plot() == plot && level.hasChunkAt(tile)
                        && current.isWithinBlockInteractionRange(tile, 0) && FacilityBlock.canAccessMenu(level, current, tile, facility)
                        && FacilityBlock.find(level, tile, level.getBlockState(tile)) == facility, player, tile, facility),
                facility.defaultName()));
    }

    @Override
    public boolean stillValid(Player player) {
        return valid.test(player);
    }

    @Override
    public FacilityName facilityName() {
        return facilityName;
    }

    public WorkplaceProgressView progress() {
        return progress;
    }

    public int capacity(int slot) {
        return capacity(slot, facility == null ? progress.level() : facility.level());
    }

    public int capacity(int slot, int targetLevel) {
        return facility == null ? Math.min(stockLimits[slot].get(), RepairStock.levelCapacity(targetLevel))
                : RepairStock.capacity(slot, targetLevel);
    }

    @Override
    public void broadcastChanges() {
        if (owner != null && facility != null && stillValid(owner)) {
            var thresholds = MineCatalog.get(owner.level().getServer()).upgrades(FacilityKind.REPAIR_STATION);
            var updated = thresholds.view(facility.progress());
            if (!updated.equals(progress)) {
                progress = updated;
                if (!owner.isFakePlayer()) {
                    PacketDistributor.sendToPlayer(owner, new ProgressUpdate(containerId, progress));
                }
            }
            for (int slot = 0; slot < SUPPLY_SLOTS; slot++) {
                stockLimits[slot].set(capacity(slot, WorkplaceProgress.MAX_LEVEL));
            }
        }
        super.broadcastChanges();
        facilityName.sync(this);
    }

    public record ProgressUpdate(int menuId, WorkplaceProgressView progress) implements CustomPacketPayload {
        public static final Type<ProgressUpdate> TYPE = new Type<>(ClockworkColonies.id("repair_station_progress"));
        static final StreamCodec<RegistryFriendlyByteBuf, ProgressUpdate> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ProgressUpdate::menuId,
                WorkplaceProgressView.CODEC, ProgressUpdate::progress,
                ProgressUpdate::new);

        @Override
        public Type<ProgressUpdate> type() {
            return TYPE;
        }

        public void apply(AbstractContainerMenu menu) {
            if (menu.containerId == menuId && menu instanceof RepairStationMenu repairStation) {
                repairStation.progress = progress;
            }
        }
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (player.containerMenu == this && stillValid(player)) {
            super.clicked(slot, button, input, player);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || !stillValid(player) || index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        var slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        var stack = slot.getItem();
        var original = stack.copy();
        boolean moved = index < SUPPLY_SLOTS ? moveItemStackTo(stack, SUPPLY_SLOTS, slots.size(), true)
                : moveItemStackTo(stack, 0, SUPPLY_SLOTS, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return original;
    }
}
