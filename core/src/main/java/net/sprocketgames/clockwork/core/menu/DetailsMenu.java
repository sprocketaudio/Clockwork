package net.sprocketgames.clockwork.core.menu;

import net.minecraft.core.BlockPos;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import org.jspecify.annotations.Nullable;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallOptions;

public final class DetailsMenu extends AbstractContainerMenu implements MenuRename.Target {
    private final Kind kind;
    private final List<Component> lines;
    private final List<ProfessionSkill> skills;
    private final Predicate<Player> valid;
    private final List<Component> checklist;
    private final boolean hallMaxed;
    private final Optional<List<GolemRoster.Row>> roster;
    private final @Nullable Supplier<ChecklistState> checkState;
    private final SimpleContainerData checkData;
    private final @Nullable Supplier<MaintenanceState> maintenanceState;
    private final SimpleContainerData maintenanceData;
    private final GolemTarget golemTarget;
    private final Inventory playerInventory;
    private final WorkerActivity.@Nullable Cargo cargo;
    private final SimpleContainer cargoView;
    private final SimpleContainerData cargoData = new SimpleContainerData(3);
    private final boolean playerSlots;
    private final int cargoSlotLimit;
    private int undisplayedCargo;
    private final @Nullable BlockPos hallOrigin;
    private Optional<TownHallOptions.View> hallOptions;
    private long refreshHallAt;

    private DetailsMenu(int id, Kind kind, List<Component> lines, List<ProfessionSkill> skills, Predicate<Player> valid,
                        List<Component> checklist, ChecklistState initial, @Nullable Supplier<ChecklistState> checkState,
                        MaintenanceState initialMaintenance, @Nullable Supplier<MaintenanceState> maintenanceState,
                        GolemTarget golemTarget, Inventory playerInventory, WorkerActivity.@Nullable Cargo cargo,
                        int cargoSlots, int cargoSlotLimit, boolean playerSlots, Optional<List<GolemRoster.Row>> roster,
                        @Nullable BlockPos hallOrigin, Optional<TownHallOptions.View> hallOptions, boolean hallMaxed) {
        super(CoreContent.DETAILS_MENU.get(), id);
        this.kind = kind;
        this.lines = List.copyOf(lines);
        this.skills = List.copyOf(skills);
        this.valid = valid;
        this.checklist = List.copyOf(checklist);
        this.hallMaxed = hallMaxed;
        this.roster = roster;
        this.hallOrigin = hallOrigin;
        this.hallOptions = hallOptions;
        this.checkState = checkState;
        this.maintenanceState = maintenanceState;
        this.golemTarget = golemTarget;
        this.playerInventory = playerInventory;
        this.cargo = cargo;
        this.cargoView = new SimpleContainer(cargoSlots);
        this.playerSlots = playerSlots;
        this.cargoSlotLimit = cargoSlotLimit;
        for (int index = 0; index < cargoSlots; index++) addSlot(new CargoSlot(index, 0, 0));
        if (playerSlots) addStandardInventorySlots(playerInventory, 0, 0);
        if (cargoSlots > 0) {
            refreshCargo();
            addDataSlots(cargoData);
        }
        this.checkData = new SimpleContainerData(checklist.isEmpty() ? 0 : 3);
        if (!checklist.isEmpty()) {
            this.checkData.set(0, initial.checked);
            this.checkData.set(1, initial.seconds);
            this.checkData.set(2, initial.paused ? 1 : 0);
            addDataSlots(checkData);
        }
        maintenanceData = new SimpleContainerData(kind == Kind.GOLEM ? 4 : 0);
        if (kind == Kind.GOLEM) {
            updateMaintenance(initialMaintenance);
            addDataSlots(maintenanceData);
        }
    }

    public static void open(ServerPlayer player, Component title, Kind kind, List<Component> lines, Predicate<Player> valid) {
        open(player, title, kind, lines, List.of(), valid);
    }

    public static void open(ServerPlayer player, Component title, Kind kind, List<Component> lines,
                            List<ProfessionSkill> skills, Predicate<Player> valid) {
        open(player, title, kind, lines, skills, valid, List.of(), () -> ChecklistState.EMPTY, () -> MaintenanceState.FULL, GolemTarget.NONE, null, false, Optional.empty(), null, false);
    }

    public static void openGolem(ServerPlayer player, MiniatureGolem golem, List<Component> lines, List<ProfessionSkill> skills,
                                 List<Component> traitTooltip, Predicate<Player> valid, Supplier<MaintenanceState> state) {
        var target = new GolemTarget(golem.getId(), golem.mayRename(player), golem, null, traitTooltip);
        var cargo = golem.cargo(player.level()).orElse(null);
        boolean playerSlots = cargo != null && golem.membership() == net.sprocketgames.clockwork.core.golem.GolemRecords.Membership.ADMITTED
                && golem.mayRename(player);
        open(player, golem.getDisplayName(), Kind.GOLEM, lines, skills, valid, List.of(), () -> ChecklistState.EMPTY, state,
                target, cargo, playerSlots, Optional.empty(), null, false);
    }

    public static void openStatue(ServerPlayer player, MiniatureStatueData statue,
                                  List<Component> lines, List<ProfessionSkill> skills, List<Component> trait,
                                  MaintenanceState maintenance, WorkerActivity.@Nullable Cargo cargo, boolean editable) {
        var level = player.level();
        var pos = statue.getBlockPos();
        open(player, statue.profileName(), Kind.GOLEM, lines, skills,
                viewer -> viewer.level() == level && viewer.isWithinBlockInteractionRange(pos, 1) && !statue.isRemoved()
                        && level.hasChunkAt(pos) && level.getBlockEntity(pos) == statue,
                List.of(), () -> ChecklistState.EMPTY, () -> maintenance, new GolemTarget(-1, editable, null, pos, trait), cargo, false, Optional.empty(), null, false);
    }

    public static void openTownHall(ServerPlayer player, Component title, List<Component> lines, Predicate<Player> valid,
                                   BlockPos origin, boolean hallMaxed, List<Component> checklist, Supplier<ChecklistState> state,
                                   Optional<List<GolemRoster.Row>> roster) {
        open(player, title, Kind.TOWN_HALL, lines, List.of(), valid, checklist, state, () -> MaintenanceState.FULL,
                GolemTarget.NONE, null, false, roster, origin, hallMaxed);
    }

    private static void open(ServerPlayer player, Component title, Kind kind, List<Component> lines,
                             List<ProfessionSkill> skills, Predicate<Player> valid, List<Component> checklist,
                             Supplier<ChecklistState> state, Supplier<MaintenanceState> maintenance, GolemTarget golemTarget,
                             WorkerActivity.@Nullable Cargo cargo, boolean playerSlots, Optional<List<GolemRoster.Row>> roster,
                             @Nullable BlockPos hallOrigin, boolean hallMaxed) {
        var options = hallOrigin == null ? Optional.<TownHallOptions.View>empty() : TownHallOptions.view(player, hallOrigin);
        var initial = state.get();
        var initialMaintenance = maintenance.get();
        int cargoSlots = cargo == null ? 0 : cargo.slots();
        int cargoLimit = cargo == null ? 0 : cargo.slotLimit();
        player.openMenu(new SimpleMenuProvider((id, inv, viewer) ->
                new DetailsMenu(id, kind, lines, skills, valid, checklist, initial, state, initialMaintenance,
                        maintenance, golemTarget, inv, cargo, cargoSlots, cargoLimit, playerSlots, roster, hallOrigin, options, hallMaxed), title), buffer -> {
            buffer.writeEnum(kind);
            buffer.writeVarInt(lines.size());
            for (Component line : lines) {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, line);
            }
            if (kind == Kind.GOLEM) {
                ProfessionSkill.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, skills);
                buffer.writeVarInt(initialMaintenance.condition());
                buffer.writeVarInt(initialMaintenance.lubrication());
                buffer.writeVarInt(initialMaintenance.speed());
                buffer.writeBoolean(initialMaintenance.needsGears());
                buffer.writeVarInt(golemTarget.entityId());
                buffer.writeBoolean(golemTarget.editable());
                buffer.writeOptional(Optional.ofNullable(golemTarget.statue()), (buf, pos) -> buf.writeBlockPos(pos));
                ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(3)).encode(buffer, golemTarget.traitTooltip());
                buffer.writeVarInt(cargoSlots);
                buffer.writeVarInt(cargoLimit);
                buffer.writeBoolean(playerSlots);
            } else {
                ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(15)).encode(buffer, checklist);
                if (!checklist.isEmpty()) {
                    buffer.writeVarInt(initial.checked);
                    buffer.writeVarInt(initial.seconds);
                    buffer.writeBoolean(initial.paused);
                }
                buffer.writeBoolean(hallMaxed);
                GolemRoster.Row.SNAPSHOT_CODEC.encode(buffer, roster);
                TownHallOptions.View.OPTIONAL_CODEC.encode(buffer, options);
            }
        });
    }

    public static DetailsMenu read(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        var kind = buffer.readEnum(Kind.class);
        int count = buffer.readVarInt();
        var lines = new ArrayList<Component>(count);
        for (int i = 0; i < count; i++) {
            lines.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer));
        }
        var skills = kind == Kind.GOLEM ? ProfessionSkill.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer) : List.<ProfessionSkill>of();
        var maintenance = kind == Kind.GOLEM
                ? new MaintenanceState(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean())
                : MaintenanceState.FULL;
        var target = kind == Kind.GOLEM ? new GolemTarget(buffer.readVarInt(), buffer.readBoolean(), null, buffer.readOptional(buf -> buf.readBlockPos()).orElse(null),
                ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(3)).decode(buffer)) : GolemTarget.NONE;
        int cargoSlots = kind == Kind.GOLEM ? buffer.readVarInt() : 0;
        int cargoLimit = kind == Kind.GOLEM ? buffer.readVarInt() : 0;
        boolean playerSlots = kind == Kind.GOLEM && buffer.readBoolean();
        var checklist = kind == Kind.TOWN_HALL ? ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(15)).decode(buffer)
                : List.<Component>of();
        var initial = checklist.isEmpty() ? ChecklistState.EMPTY
                : new ChecklistState(buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean());
        boolean hallMaxed = kind == Kind.TOWN_HALL && buffer.readBoolean();
        var roster = kind == Kind.TOWN_HALL ? GolemRoster.Row.SNAPSHOT_CODEC.decode(buffer) : Optional.<List<GolemRoster.Row>>empty();
        var options = kind == Kind.TOWN_HALL ? TownHallOptions.View.OPTIONAL_CODEC.decode(buffer) : Optional.<TownHallOptions.View>empty();
        return new DetailsMenu(id, kind, lines, skills, player -> true, checklist, initial, null, maintenance, null, target,
                inventory, null, cargoSlots, cargoLimit, playerSlots, roster, null, options, hallMaxed);
    }

    public Kind kind() {
        return kind;
    }

    public List<Component> lines() {
        if (hallOptions.isEmpty()) return lines;
        var view = hallOptions.orElseThrow();
        var workers = view.workforce();
        var status = new ArrayList<>(List.of(lines.getFirst(),
                Component.translatable("clockwork_core.town_hall.territory", view.territory()),
                Component.translatable("clockwork_core.town_hall.workers", view.admitted(), view.capacity()),
                Component.translatable("clockwork_core.town_hall.worker_status", workers.working(), workers.idle())));
        if (workers.unavailable() > 0) {
            status.add(Component.translatable("clockwork_core.town_hall.workers_unavailable", workers.unavailable()));
        }
        return List.copyOf(status);
    }

    public boolean hallMaxed() { return hallMaxed; }

    public Optional<TownHallOptions.View> hallOptions() { return hallOptions; }

    public void acceptHallOptions(Optional<TownHallOptions.View> options) { hallOptions = options; }

    public static int hallButton(int choice, TownHallOptions.View view) {
        return choice == 0 ? 0 : choice + 3 * (choice == 1 ? view.territory() : view.capacity());
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer server) || player.containerMenu != this || hallOrigin == null
                || button < 0 || !stillValid(player)) return false;
        int choice = button % 3;
        var view = TownHallOptions.view(server, hallOrigin);
        if (view.isEmpty() || hallButton(choice, view.get()) != button) return false;
        boolean invoked = TownHallOptions.invoke(server, hallOrigin, choice);
        if (player.containerMenu == this) syncHallOptions(server);
        return invoked;
    }

    public void locateWorker(ServerPlayer player, int row) {
        if (player.containerMenu != this || hallOrigin == null || player.isSpectator() || !stillValid(player)) return;
        var level = player.level();
        var hall = TownHallData.get(level).at(level, hallOrigin);
        if (hall == null || !hall.owner().equals(SettlementOwner.of(player))) return;
        var rows = roster.orElse(List.of());
        if (row < 0 || row >= rows.size()) return;
        rows.get(row).locateId().flatMap(id -> GolemRoster.locate(level, hall.id(), id)).ifPresentOrElse(target -> {
            PacketDistributor.sendToPlayer(player, target);
            player.closeContainer();
        }, () -> StatusMessage.show(player, Component.translatable("clockwork_core.town_hall.roster.locate_unavailable")));
    }

    private void syncHallOptions(ServerPlayer player) {
        var next = TownHallOptions.view(player, hallOrigin);
        if (!next.equals(hallOptions)) {
            hallOptions = next;
            if (!player.isFakePlayer()) PacketDistributor.sendToPlayer(player, new TownHallOptions.Update(containerId, next));
        }
    }

    public List<ProfessionSkill> skills() {
        return skills;
    }

    public int golemEntityId() {
        return golemTarget.entityId();
    }

    public @Nullable BlockPos statuePos() { return golemTarget.statue(); }

    public boolean canRenameGolem() {
        return golemTarget.editable();
    }

    public List<Component> traitTooltip() {
        return golemTarget.traitTooltip();
    }

    @Override
    public boolean rename(ServerPlayer player, String name) {
        return renameGolem(player, name);
    }

    public boolean renameGolem(ServerPlayer player, String name) {
        if (player.containerMenu != this || !stillValid(player) || !golemTarget.editable()) return false;
        if (golemTarget.entity() != null) return golemTarget.entity().rename(player, name);
        return golemTarget.statue() != null && player.level().getBlockEntity(golemTarget.statue())
                instanceof MiniatureStatueData statue && statue.rename(player, name);
    }

    public Optional<List<GolemRoster.Row>> roster() { return roster; }

    public List<Component> checklist() {
        return checklist;
    }

    public ChecklistState checklistState() {
        return checklist.isEmpty() ? ChecklistState.EMPTY : new ChecklistState(checkData.get(0), checkData.get(1), checkData.get(2) != 0);
    }

    public MaintenanceState maintenance() {
        return kind != Kind.GOLEM ? MaintenanceState.FULL : new MaintenanceState(
                maintenanceData.get(0), maintenanceData.get(1), maintenanceData.get(2), maintenanceData.get(3) != 0);
    }

    private void updateMaintenance(MaintenanceState state) {
        maintenanceData.set(0, state.condition());
        maintenanceData.set(1, state.lubrication());
        maintenanceData.set(2, state.speed());
        maintenanceData.set(3, state.needsGears() ? 1 : 0);
    }

    @Override
    public void broadcastChanges() {
        if (!checklist.isEmpty() && checkState != null) {
            var state = checkState.get();
            checkData.set(0, state.checked);
            checkData.set(1, state.seconds);
            checkData.set(2, state.paused ? 1 : 0);
        }
        if (kind == Kind.GOLEM && maintenanceState != null) {
            updateMaintenance(maintenanceState.get());
        }
        if (hallOrigin != null && playerInventory.player instanceof ServerPlayer player
                && player.level().getGameTime() >= refreshHallAt && stillValid(player)) {
            refreshHallAt = player.level().getGameTime() + 20;
            syncHallOptions(player);
        }
        refreshCargo();
        super.broadcastChanges();
    }

    public int cargoSlots() { return cargoView.getContainerSize(); }

    public boolean hasPlayerSlots() { return playerSlots; }

    public int cargoCount() { return cargoData.get(0); }

    public int cargoCapacity() { return cargoData.get(1); }

    public boolean cargoEditable() { return cargoData.get(2) != 0; }

    public void positionSlots(int cargoX, int cargoY, int inventoryX, int inventoryY) {
        for (int index = 0; index < cargoSlots(); index++) {
            positionSlot(index, new CargoSlot(index, cargoX + 18 * index, cargoY));
        }
        if (playerSlots) {
            for (int index = 0; index < 36; index++) {
                int slot = index < 27 ? index + 9 : index - 27;
                int y = index < 27 ? inventoryY + 18 * (index / 9) : inventoryY + 58;
                positionSlot(cargoSlots() + index, new Slot(playerInventory, slot, inventoryX + 18 * (index % 9), y));
            }
        }
    }

    private void positionSlot(int index, Slot slot) {
        slot.index = index;
        slots.set(index, slot);
    }

    private void refreshCargo() {
        if (cargo == null) return;
        var items = cargo.items();
        for (int slot = 0; slot < cargoSlots(); slot++) {
            var item = items.get(slot);
            if (!ItemStack.matches(cargoView.getItem(slot), item)) cargoView.setItem(slot, item);
        }
        int count = cargo.count();
        undisplayedCargo = count - items.stream().mapToInt(ItemStack::getCount).sum();
        cargoData.set(0, count);
        cargoData.set(1, cargo.capacity());
        cargoData.set(2, playerSlots && playerInventory.player instanceof ServerPlayer player && cargo.mayEdit(player) ? 1 : 0);
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (!playerSlots || !stillValid(player) || input == ContainerInput.CLONE
                || input == ContainerInput.QUICK_CRAFT && getQuickcraftType(button) == 2) {
            return;
        }
        refreshCargo();
        if (!cargoEditable()) return;
        if (input == ContainerInput.SWAP && button != 40 && (button < 0 || button >= 9)) return;
        if (input == ContainerInput.SWAP && slot >= 0 && slot < cargoSlots() && getSlot(slot).hasItem()) {
            var held = playerInventory.getItem(button);
            var stored = getSlot(slot).getItem();
            if (ItemStack.matches(held, stored) || held.getCount() > getSlot(slot).getMaxStackSize(held)) return;
        }
        List<ItemStack> before = cargo == null ? List.of() : cargo.items();
        super.clicked(slot, button, input, player);
        if (cargo != null) {
            var after = java.util.stream.IntStream.range(0, cargoSlots()).mapToObj(cargoView::getItem).toList();
            for (int index = 0; index < cargoSlots(); index++) {
                if (!ItemStack.matches(before.get(index), after.get(index))) {
                    cargo.update(after, input == ContainerInput.SWAP && slot < cargoSlots() ? slot : -1);
                    refreshCargo();
                    break;
                }
            }
        }
    }

    private final class CargoSlot extends Slot {
        CargoSlot(int index, int x, int y) {
            super(cargoView, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            int limit = getMaxStackSize(stack);
            return cargoEditable() && limit > 0
                    && (!ItemStack.isSameItemSameComponents(stack, getItem()) || getItem().getCount() <= limit);
        }

        @Override
        public boolean allowModification(Player player) { return cargoEditable(); }

        @Override
        public boolean mayPickup(Player player) { return cargoEditable(); }

        @Override
        public int getMaxStackSize() { return cargoSlotLimit; }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            int others = undisplayedCargo - getItem().getCount();
            for (int index = 0; index < cargoSlots(); index++) others += cargoView.getItem(index).getCount();
            return Math.max(0, Math.min(super.getMaxStackSize(stack), cargoCapacity() - others));
        }
    }

    public record ChecklistState(int checked, int seconds, boolean paused) {
        private static final ChecklistState EMPTY = new ChecklistState(0, 0, false);
        public ChecklistState(int checked, int seconds) {
            this(checked, seconds, false);
        }
        public boolean met(int index) { return (checked & (1 << index)) != 0; }
    }

    public record MaintenanceState(int condition, int lubrication, int speed, boolean needsGears) {
        private static final MaintenanceState FULL = new MaintenanceState(100, 100, 100, false);
    }

    private record GolemTarget(int entityId, boolean editable, @Nullable MiniatureGolem entity, @Nullable BlockPos statue, List<Component> traitTooltip) {
        private static final GolemTarget NONE = new GolemTarget(-1, false, null, null, List.of());
    }

    @Override
    public boolean stillValid(Player player) {
        return valid.test(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!playerSlots || !cargoEditable() || !stillValid(player) || index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        var slot = getSlot(index);
        var stack = slot.getItem();
        var previous = stack.copy();
        if (stack.isEmpty() || !(index < cargoSlots() ? moveItemStackTo(stack, cargoSlots(), slots.size(), true)
                : moveItemStackTo(stack, 0, cargoSlots(), false))) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return previous;
    }

    public enum Kind { GOLEM, TOWN_HALL }
}
