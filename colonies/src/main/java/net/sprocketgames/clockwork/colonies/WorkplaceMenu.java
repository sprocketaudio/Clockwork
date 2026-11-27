package net.sprocketgames.clockwork.colonies;

import java.util.Objects;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import org.jspecify.annotations.Nullable;

public final class WorkplaceMenu extends AbstractContainerMenu implements FacilityName.Menu {
    public static final int RELEASE = 1;
    public static final int RECOVER = 4;
    public static final int MINE_FIRST_MACHINE = MineSettings.FIRST_MACHINE_SLOT;

    private final FacilityKind kind;
    private final FacilityName facilityName;
    private final BlockPos tile;
    private final @Nullable ServerPlayer owner;
    private final ColoniesData.@Nullable Facility facility;
    private final ColoniesData.@Nullable Plot openedPlot;
    private final int supplySlots;
    private @Nullable WorkplaceView view;
    private GoodsView goods = GoodsView.EMPTY;
    private @Nullable UUID displayedWorker;
    private long observedRevision = -1;
    private long inventoryRevision = -1;
    private long nextCandidateCheck;
    private @Nullable MineCatalog mineCatalog;
    private int revision;
    private final net.minecraft.world.inventory.DataSlot boostSeconds = net.minecraft.world.inventory.DataSlot.standalone();

    private final net.minecraft.world.inventory.DataSlot boostChargeSeconds = net.minecraft.world.inventory.DataSlot.standalone();
    private final net.minecraft.world.inventory.DataSlot boostSpeed = net.minecraft.world.inventory.DataSlot.standalone();

    public int remainingBoostSeconds() { return boostSeconds.get(); }
    public int boostSecondsPerItem() { return boostChargeSeconds.get(); }
    public int boostSpeedPercent() { return boostSpeed.get(); }

    private WorkplaceMenu(int id, Inventory inventory, FacilityKind kind, BlockPos tile,
                          @Nullable ServerPlayer owner, ColoniesData.@Nullable Facility facility) {
        super(ColoniesContent.WORKPLACE_MENU.get(), id);
        this.kind = kind;
        facilityName = new FacilityName(owner, tile, facility);
        this.tile = tile;
        this.owner = owner;
        this.facility = facility;
        this.openedPlot = facility == null ? null : facility.plot();
        supplySlots = kind.inventorySize;
        var supplies = facility == null ? new SimpleContainer(supplySlots) : facility.inventory();
        for (int slot = 0; slot < supplySlots; slot++) {
            addSlot(new SupplySlot(supplies, slot, ProducerLayout.supplyX(kind, slot), ProducerLayout.SUPPLY_Y));
        }
        if (ProductionBoost.supports(kind)) {
            addDataSlot(boostSeconds);
            addDataSlot(boostChargeSeconds);
        }
        if (ProductionBoost.supports(kind) || kind == FacilityKind.FORGE) addDataSlot(boostSpeed);
        addStandardInventorySlots(inventory, ProducerLayout.INVENTORY_X, ProducerLayout.INVENTORY_Y);
    }

    static void open(ServerPlayer player, BlockPos tile, ColoniesData.Facility facility) {
        player.openMenu(new SimpleMenuProvider((id, inv, viewer) -> new WorkplaceMenu(id, inv, facility.kind(), tile, player, facility),
                facility.defaultName()), buf -> buf.writeEnum(facility.kind()));
    }

    static WorkplaceMenu read(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new WorkplaceMenu(id, inventory, buf.readEnum(FacilityKind.class), BlockPos.ZERO, null, null);
    }

    public FacilityKind kind() { return kind; }
    @Override
    public FacilityName facilityName() { return facilityName; }
    public @Nullable WorkplaceView view() { return view; }
    public void accept(WorkplaceView view) { this.view = view; }
    public GoodsView goods() { return goods; }
    public void accept(GoodsView goods) { this.goods = goods; }

    public boolean takeGoods(Player player, long revision, int stack) {
        if (facility == null || !canEdit(player) || !getCarried().isEmpty() || revision != facility.goodsRevision()) {
            return false;
        }
        boolean taken = facility.takeGoods(player.getInventory(), stack);
        if (taken) broadcastChanges();
        return taken;
    }

    public static int buttonId(int revision, int action) {
        return (revision << 4) | action;
    }

    @Override
    public boolean stillValid(Player viewer) {
        if (owner == null) {
            return true;
        }
        var level = owner.level();
        return viewer == owner && facility != null && facility.plot() == openedPlot
                && level.hasChunkAt(tile) && owner.isWithinBlockInteractionRange(tile, 0)
                && FacilityBlock.canAccessMenu(level, owner, tile, facility)
                && FacilityBlock.find(level, tile, level.getBlockState(tile)) == facility;
    }

    @Override
    public void broadcastChanges() {
        if (owner != null && facility != null) {
            if (ProductionBoost.supports(kind)) {
                var boost = ProductionBoost.settings(owner.level()).timed(kind);
                boostSeconds.set(Math.ceilDiv(facility.boostRemaining(), 20));
                boostChargeSeconds.set(Math.ceilDiv(boost.activeTicks(), 20));
                boostSpeed.set(boost.speedPercent());
            } else if (kind == FacilityKind.FORGE) {
                boostSpeed.set(ProductionBoost.settings(owner.level()).blazePowderSpeedPercent());
            }
        }
        super.broadcastChanges();
        facilityName.sync(this);
        if (owner == null || facility == null || !stillValid(owner)) {
            return;
        }
        if (goods.revision() != facility.goodsRevision()) {
            goods = new GoodsView(facility.goodsRevision(), facility.goodsContents(), facility.goodsBlocked());
            if (!owner.isFakePlayer()) {
                PacketDistributor.sendToPlayer(owner, new GoodsView.Update(containerId, goods));
            }
        }
        var level = owner.level();
        var data = ColoniesData.get(level);
        boolean rosterChanged = observedRevision != data.workplaceRevision();
        var worker = facility.worker();
        var catalog = MineCatalog.get(level.getServer());
        var thresholds = catalog.upgrades(kind);
        if (catalog != mineCatalog) {
            facility.progress().normalizeExperience(thresholds);
        }
        boolean inventoryChanged = inventoryRevision != facility.inventoryRevision();
        boolean levelChanged = catalog != mineCatalog || (view != null && view.progress().level() != facility.level());
        boolean checkCandidates = worker == null && level.getGameTime() >= nextCandidateCheck;
        var entity = worker == null ? null : level.getEntity(worker);
        Component name = worker == null ? null : entity == null
                ? Component.translatable("clockwork_colonies.worker_away") : entity.getDisplayName();
        boolean sameOverview = view != null && !rosterChanged
                && Objects.equals(displayedWorker, worker) && Objects.equals(view.worker(), name)
                && view.focuses().equals(facility.focuses()) && view.progress().experience() == facility.experience();
        if (sameOverview && !inventoryChanged && !levelChanged && !checkCandidates) {
            return;
        }
        List<WorkplaceView.Candidate> candidates = List.of();
        if (worker == null) {
            candidates = !rosterChanged && !checkCandidates && view != null && displayedWorker == null
                    ? view.candidates() : candidates(level, data, facility);
        }
        var outputs = facility.outputs(level);
        var progress = thresholds.view(facility.progress());
        List<Optional<Item>> focusInputs = kind == FacilityKind.FORGE ? ForgeCatalog.focusInputs(level, facility.focuses()) : List.of();
        displayedWorker = worker;
        observedRevision = data.workplaceRevision();
        inventoryRevision = facility.inventoryRevision();
        mineCatalog = catalog;
        if (sameOverview && candidates.equals(view.candidates()) && view.outputs().equals(outputs)
                && view.focuses().equals(facility.focuses()) && progress.equals(view.progress()) && focusInputs.equals(view.focusInputs())) {
            return;
        }
        revision = (revision + 1) & 0x0fffffff;
        view = new WorkplaceView(revision, name, candidates, outputs, facility.focuses(), data.hasRecovery(facility), progress, focusInputs);
        if (!owner.isFakePlayer()) {
            PacketDistributor.sendToPlayer(owner, new WorkplaceView.Update(containerId, view));
        }
    }

    private List<WorkplaceView.Candidate> candidates(ServerLevel level, ColoniesData data, ColoniesData.Facility facility) {
        nextCandidateCheck = level.getGameTime() + 20;
        return WorkerRoster.available(level, data, facility, tile);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (owner == null || facility == null || !stillValid(player) || owner.containerMenu != this) {
            return false;
        }
        int action = id & 15;
        var level = owner.level();
        if (!ClaimAccess.canEdit(level, owner, InteractionHand.MAIN_HAND, tile)) {
            return false;
        }
        var data = ColoniesData.get(level);
        var shown = view;
        if (shown == null || shown.revision() != (id >>> 4)) {
            broadcastChanges();
            return false;
        }
        boolean success = switch (action) {
            case RELEASE -> {
                boolean sameWorker = observedRevision == data.workplaceRevision()
                        && displayedWorker != null && displayedWorker.equals(facility.worker());
                if (sameWorker) {
                    data.release(level, facility);
                }
                yield sameWorker;
            }
            case RECOVER -> {
                if (shown.recovery() && observedRevision == data.workplaceRevision()) {
                    data.recover(facility, player.getInventory());
                    yield true;
                }
                yield false;
            }
            default -> false;
        };
        if (!success) {
            observedRevision = -1;
        }
        broadcastChanges();
        return success;
    }

    public boolean assignWorker(Player player, int revision, UUID workerId) {
        if (owner == null || facility == null || !canEdit(player)) {
            return false;
        }
        var level = owner.level();
        var data = ColoniesData.get(level);
        if (view == null || view.revision() != revision || observedRevision != data.workplaceRevision()
                || view.candidates().stream().noneMatch(candidate -> candidate.id().equals(workerId))
                || !(level.getEntity(workerId) instanceof MiniatureGolem worker)
                || !WorkerRoster.eligible(level, data, facility, tile, worker) || !data.assign(facility, workerId)) {
            observedRevision = -1;
            broadcastChanges();
            return false;
        }
        TownHallAdvancement.recheck(level, facility.settlement());
        ColonyAchievements.assigned(owner, facility, worker);
        broadcastChanges();
        return true;
    }

    public boolean selectFocus(Player player, int revision, Optional<Item> item) {
        if (owner == null || facility == null || !canEdit(player)) {
            return false;
        }
        broadcastChanges();
        if (view == null || view.revision() != revision
                || (item.isPresent() && view.outputs().stream().noneMatch(output -> output.usable() && output.item() == item.get()))) {
            return false;
        }
        if (item.isEmpty()) {
            facility.progress().setFocuses(List.of());
        } else {
            var selected = new java.util.ArrayList<>(facility.focuses());
            if (!selected.remove(item.get())) {
                if (facility.level() == 1) {
                    selected.clear();
                } else if (selected.size() >= facility.level()) {
                    return false;
                }
                selected.add(item.get());
            }
            facility.progress().setFocuses(selected);
        }
        broadcastChanges();
        return true;
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (canEdit(player)) {
            super.clicked(slot, button, input, player);
            if (owner != null) {
                broadcastChanges();
            }
        }
    }

    private boolean canEdit(Player player) {
        return owner == null || (owner.containerMenu == this && stillValid(player)
                && ClaimAccess.canEdit(owner.level(), owner, InteractionHand.MAIN_HAND, tile));
    }

    private boolean accepts(int slot, ItemStack stack) {
        if (kind == FacilityKind.HUSBANDRY) {
            return HusbandryWork.accepts(owner == null ? null : owner.level(), slot, stack);
        }
        if (kind == FacilityKind.FORGE) {
            if (owner != null) {
                return ForgeWork.accepts(owner.level(), slot, stack);
            }
            return switch (slot) {
                case ForgeCatalog.FUEL_SLOT -> stack.is(ForgeCatalog.FUEL);
                case ForgeCatalog.BLAZE_SLOT -> stack.is(net.minecraft.world.item.Items.BLAZE_POWDER);
                default -> !stack.is(ForgeCatalog.FUEL) && !stack.is(net.minecraft.world.item.Items.BLAZE_POWDER);
            };
        }
        if (kind == FacilityKind.MINE && slot >= MINE_FIRST_MACHINE) {
            return owner == null ? MineCatalog.ClientSources.accepts(stack.getItem())
                    : MineCatalog.get(owner.level().getServer()).accepts(stack.getItem());
        }
        var catalog = owner == null ? null : MineCatalog.get(owner.level().getServer());
        return kind.supplySlot(stack, catalog) == (kind.isPlantingSlot(slot) ? 0 : slot);
    }


    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!canEdit(player) || index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        var stack = slot.getItem();
        var original = stack.copy();
        boolean moved = index < supplySlots ? moveItemStackTo(stack, supplySlots, slots.size(), true)
                : moveItemStackTo(stack, 0, supplySlots, false);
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

    private final class SupplySlot extends Slot {
        private final int supplyIndex;

        SupplySlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
            this.supplyIndex = index;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && accepts(supplyIndex, stack) && (owner == null || canEdit(owner));
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && canEdit(player);
        }

        @Override
        public int getMaxStackSize() {
            return kind == FacilityKind.FORGE || (kind == FacilityKind.HUSBANDRY && supplyIndex == HusbandryWork.FEED)
                    || supplyIndex == kind.boneMealSlot() || (kind.usesPickaxe() && supplyIndex == 1)
                    ? super.getMaxStackSize() : 1;
        }

        @Override
        public boolean isActive() {
            int level = facility == null ? view == null ? 1 : view.progress().level() : facility.level();
            if (kind == FacilityKind.MINE && supplyIndex >= MINE_FIRST_MACHINE) {
                return supplyIndex - MINE_FIRST_MACHINE < level;
            }
            if (kind == FacilityKind.FORGE && supplyIndex >= ForgeCatalog.FIRST_INPUT && supplyIndex < ForgeCatalog.BLAZE_SLOT) {
                return supplyIndex - ForgeCatalog.FIRST_INPUT < level;
            }
            if (kind == FacilityKind.HUSBANDRY && supplyIndex == HusbandryWork.SECOND_ANIMAL) {
                return level >= 3;
            }
            return supplyIndex != kind.secondPlantingSlot() || level >= 2;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (kind.isPlantingSlot(supplyIndex) && facility != null && owner != null) {
                GrowerWork.plantingChanged(owner.level(), facility);
            } else if (kind == FacilityKind.HUSBANDRY && supplyIndex != HusbandryWork.FEED && facility != null && owner != null) {
                facility.outputs(owner.level());
                FacilityMarker.sync(owner.level(), facility);
            }
        }
    }
}
