package net.sprocketgames.clockwork.colonies.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.ScrollWheelHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WarehouseView;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.client.gui.ClockworkButton;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class WarehouseScreen extends FacilityScreen<WarehouseMenu> {
    private static final int PANEL_X = 173;
    private static final int PANEL_WIDTH = 156;
    private static final int HAULERS_PANEL_Y = 17;
    private static final int LEVEL_PANEL_Y = 137;
    private static final int LEVEL_Y = 145;
    private static final int METER_WIDTH = 100;
    private static final int CONTROL_X = PANEL_X + 8;
    private static final int CONTROL_WIDTH = PANEL_WIDTH - 16;
    private static final int POSITIONS = 3;
    private static final int FIRST_ROW_Y = 44;
    private static final int ROW_SPACING = 21;
    private static final int BUTTON_HEIGHT = 20;
    private static final int OPTION_HEIGHT = 15;
    private static final int VISIBLE_OPTIONS = 3;
    private static final int SCROLL_WIDTH = 5;
    private static final int SCROLL_X = CONTROL_X + CONTROL_WIDTH - SCROLL_WIDTH;
    private static final int NO_WORKERS_Y = 113;
    private static final int RECOVER_WIDTH = 82;
    private static final int REQUEST_TIMEOUT_TICKS = 40;
    private final WorkerChoiceButton[] pickers = new WorkerChoiceButton[POSITIONS];
    private final WorkerChoiceButton[] options = new WorkerChoiceButton[VISIBLE_OPTIONS];
    private final ScrollWheelHandler wheel = new ScrollWheelHandler();
    private @Nullable WarehouseView view;
    private ClockworkButton recover;
    private ClockworkButton lockSlots;
    private boolean editingLocks;
    private int openRow = -1;
    private int firstOption;
    private int requestTicks;

    WarehouseScreen(WarehouseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 336, 152, "icon_crate_16", 7, -10, "warehouse");
    }

    @Override
    protected void init() {
        super.init();
        openRow = -1;
        lockSlots = addRenderableWidget(new ClockworkButton(leftPos + 91, topPos + 71, 79, 13,
                lockButtonLabel(), button -> {
                    editingLocks = !editingLocks;
                    button.setMessage(lockButtonLabel());
                }));
        lockSlots.setTooltip(Tooltip.create(tr("warehouse_lock_help")));
        for (int row = 0; row < POSITIONS; row++) {
            int position = row;
            int y = topPos + rowY(row);
            pickers[row] = addRenderableWidget(new WorkerChoiceButton(leftPos + CONTROL_X, y, CONTROL_WIDTH,
                    BUTTON_HEIGHT, () -> openRow == position, () -> togglePicker(position)));
        }
        recover = addRenderableWidget(new ClockworkButton(leftPos + CONTROL_X + CONTROL_WIDTH - RECOVER_WIDTH,
                topPos + HAULERS_PANEL_Y + 4, RECOVER_WIDTH, tr("recover"), button -> change(-1, null)));
        for (int row = 0; row < options.length; row++) {
            int offset = row;
            options[row] = addRenderableWidget(new WorkerChoiceButton(leftPos + CONTROL_X, topPos, CONTROL_WIDTH,
                    OPTION_HEIGHT, null, () -> choose(firstOption + offset)));
        }
        updateView();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (view != menu.view()) {
            updateView();
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (requestTicks > 0 && --requestTicks == 0) {
            updateControls();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        ClockworkUi.slice(graphics, "9slice_main_32", leftPos, topPos - 16, imageWidth, 184);
        extractFacilityHeader(graphics);
        ClockworkUi.slice(graphics, "9slice_inset_24", leftPos + PANEL_X, topPos + HAULERS_PANEL_Y,
                PANEL_WIDTH, 114);
        ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + PANEL_X, topPos + LEVEL_PANEL_Y, PANEL_WIDTH, 24);
        ClockworkUi.slots(graphics, menu.slots, leftPos, topPos);
    }

    @Override
    protected void extractSlot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
        boolean locked = menu.storageSlotLocked(slot.index);
        if (locked && !slot.hasItem()) {
            var reservation = menu.storageSlotReservation(slot.index);
            if (reservation != null) {
                BuiltInRegistries.ITEM.getOptional(reservation).ifPresent(item ->
                        extractSlotHint(graphics, slot, new ItemStack(item)));
            }
        }
        super.extractSlot(graphics, slot, mouseX, mouseY);
        if (locked) {
            int x = slot.x + 10;
            int y = slot.y;
            graphics.fill(x + 1, y, x + 5, y + 4, ClockworkUi.INK);
            graphics.fill(x + 2, y + 1, x + 4, y + 3, 0xffd6af79);
            graphics.fill(x, y + 3, x + 6, y + 7, ClockworkUi.INK);
            graphics.fill(x + 1, y + 4, x + 5, y + 6, 0xffeac28a);
        }
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot == null || !WarehouseMenu.isStorageSlot(hoveredSlot.index)) return lines;
        var hints = lockHints(hoveredSlot.index);
        if (hints.isEmpty()) return lines;
        var tooltip = new ArrayList<>(lines);
        tooltip.addAll(hints);
        return tooltip;
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot != null && WarehouseMenu.isStorageSlot(hoveredSlot.index)
                && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            var hints = lockHints(hoveredSlot.index);
            if (!hints.isEmpty()) {
                graphics.setTooltipForNextFrame(hints.stream().flatMap(hint -> font.split(hint, 180).stream()).toList(), mouseX, mouseY);
            }
        }
    }

    private List<Component> lockHints(int slot) {
        boolean locked = menu.storageSlotLocked(slot);
        var hints = new ArrayList<Component>(3);
        if (locked) {
            var reservation = menu.storageSlotReservation(slot);
            if (reservation != null) {
                var name = BuiltInRegistries.ITEM.getOptional(reservation)
                        .map(item -> new ItemStack(item).getHoverName()).orElseGet(() -> Component.literal(reservation.toString()));
                hints.add(tr("warehouse_reserved_item", name).withStyle(ChatFormatting.GOLD));
            } else {
                hints.add(tr("warehouse_awaiting_item").withStyle(ChatFormatting.GOLD));
            }
            hints.add(tr("warehouse_automation_locked").withStyle(ChatFormatting.GOLD));
        }
        if (editingLocks) hints.add(tr(locked ? "warehouse_click_unlock" : "warehouse_click_lock").withStyle(ChatFormatting.GRAY));
        return hints;
    }

    private Component lockButtonLabel() {
        return tr(editingLocks ? "warehouse_finish_locking" : "warehouse_lock_slots");
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        ClockworkUi.label(graphics, font, playerInventoryTitle, 8, 75, 66, ClockworkUi.TEXT);
        graphics.text(font, tr("warehouse_haulers"), CONTROL_X, HAULERS_PANEL_Y + 10, ClockworkUi.INK, false);
        if (view == null) {
            return;
        }
        if (openRow < 0 || optionsY() + optionsHeight() <= LEVEL_Y - 2) {
            var progress = view.progress();
            int meterX = CONTROL_X + CONTROL_WIDTH - METER_WIDTH + 1;
            int meterY = LEVEL_Y - 2;
            ClockworkUi.label(graphics, font, tr("level", progress.level()), CONTROL_X, LEVEL_Y,
                    meterX - CONTROL_X - 4, ClockworkUi.TEXT);
            ClockworkUi.experienceMeter(graphics, meterX, meterY, progress.progress());
            if (inside(mouseX, mouseY, CONTROL_X, meterY, meterX + METER_WIDTH - CONTROL_X, 10)) {
                graphics.setTooltipForNextFrame(WorkplaceXpTooltip.lines(font, FacilityKind.WAREHOUSE, progress), mouseX, mouseY);
            }
        }
        for (int row = 0; row < POSITIONS; row++) {
            if (covered(row)) {
                continue;
            }
            int y = rowY(row);
            if (row >= unlocked()) {
                ClockworkUi.button(graphics, "button_disabled_72x20", CONTROL_X, y, CONTROL_WIDTH, BUTTON_HEIGHT);
                ClockworkUi.label(graphics, font, slotLabel(row, tr("warehouse_locked")), CONTROL_X + 6, y + 6,
                        CONTROL_WIDTH - 12, ClockworkUi.MUTED);
            }
        }
        if (openRow < 0 && candidates().isEmpty() && view.haulers().stream().anyMatch(Optional::isEmpty)) {
            ClockworkUi.label(graphics, font, tr("no_free_golems"), CONTROL_X + 1, NO_WORKERS_Y,
                    CONTROL_WIDTH - 2, ClockworkUi.SECONDARY_INK, false);
        }
        if (openRow >= 0 && maxScroll() > 0) {
            int top = optionsY();
            int thumb = top + (optionsHeight() - thumbHeight()) * firstOption / maxScroll();
            graphics.fill(SCROLL_X, top, SCROLL_X + SCROLL_WIDTH, top + optionsHeight(), ClockworkUi.SECONDARY_INK);
            graphics.fill(SCROLL_X + 1, thumb, SCROLL_X + SCROLL_WIDTH - 1, thumb + thumbHeight(), ClockworkUi.MUTED);
        }
    }

    private void updateView() {
        var previous = view;
        view = menu.view();
        if (previous == null || view == null || previous.revision() != view.revision()) {
            requestTicks = 0;
        }
        updateControls();
    }

    private void updateControls() {
        if (openRow >= 0 && !canChoose(openRow)) {
            openRow = -1;
        }
        firstOption = Math.clamp(firstOption, 0, maxScroll());
        for (int row = 0; row < POSITIONS; row++) {
            var picker = pickers[row];
            var name = assigned(row);
            picker.visible = row < unlocked() && !covered(row);
            picker.active = requestTicks == 0 && canChoose(row);
            picker.setMessage(slotLabel(row, name.orElseGet(() -> tr("choose_worker"))));
            picker.setTooltip(name.map(Tooltip::create).orElse(null));
        }
        recover.visible = view != null && view.recovery() && openRow < 0;
        recover.active = requestTicks == 0;
        for (int row = 0; row < options.length; row++) {
            var option = options[row];
            int index = firstOption + row;
            option.visible = openRow >= 0 && index < optionCount();
            if (option.visible) {
                option.setY(topPos + optionsY() + row * OPTION_HEIGHT);
                option.setWidth(CONTROL_WIDTH - (maxScroll() > 0 ? 8 : 0));
                var candidate = optionAt(index);
                option.setMessage(candidate == null ? tr("worker_none") : candidate.name());
                option.setTooltip(candidate == null ? null : Tooltip.create(candidateDetails(candidate)));
            }
        }
    }

    private int unlocked() {
        return view == null ? 0 : view.haulers().size();
    }

    private Optional<Component> assigned(int row) {
        return row < unlocked() ? view.haulers().get(row) : Optional.empty();
    }

    private List<WorkplaceView.Candidate> candidates() {
        return view == null ? List.of() : view.candidates();
    }

    private boolean canChoose(int row) {
        return row < unlocked() && (assigned(row).isPresent() || !candidates().isEmpty());
    }

    private static Component candidateDetails(WorkplaceView.Candidate candidate) {
        var pos = candidate.position();
        return tr("candidate_tooltip", candidate.name(), pos.getX(), pos.getY(), pos.getZ());
    }

    private static Component slotLabel(int row, Component name) {
        return tr("warehouse_slot", row + 1, name);
    }

    private static int rowY(int row) {
        return FIRST_ROW_Y + row * ROW_SPACING;
    }

    private int optionsY() {
        return rowY(openRow) + BUTTON_HEIGHT + 1;
    }

    private int optionCount() {
        return openRow < 0 ? 0 : 1 + (assigned(openRow).isPresent() ? 0 : candidates().size());
    }

    private WorkplaceView.@Nullable Candidate optionAt(int index) {
        return index == 0 ? null : candidates().get(index - 1);
    }

    private int optionsHeight() {
        return Math.min(VISIBLE_OPTIONS, optionCount()) * OPTION_HEIGHT;
    }

    private boolean covered(int row) {
        return openRow >= 0 && rowY(row) < optionsY() + optionsHeight() && rowY(row) + BUTTON_HEIGHT > optionsY();
    }

    private int maxScroll() {
        return Math.max(0, optionCount() - VISIBLE_OPTIONS);
    }

    private int thumbHeight() {
        return Math.max(8, optionsHeight() * VISIBLE_OPTIONS / optionCount());
    }

    private void togglePicker(int row) {
        openRow = openRow == row ? -1 : row;
        firstOption = 0;
        updateControls();
    }

    private void closePicker() {
        int row = openRow;
        openRow = -1;
        updateControls();
        if (pickers[row].visible) {
            setFocused(pickers[row]);
        }
    }

    private void choose(int index) {
        if (view != menu.view()) {
            updateView();
            return;
        }
        var candidate = optionAt(index);
        if (candidate != null || assigned(openRow).isPresent()) {
            change(openRow, candidate == null ? null : candidate.id());
        }
        closePicker();
    }

    private void change(int row, @Nullable UUID worker) {
        if (view != menu.view()) {
            updateView();
        } else if (view != null && requestTicks == 0) {
            ClientPacketDistributor.sendToServer(new WarehouseView.Change(menu.containerId, view.revision(), row,
                    Optional.ofNullable(worker)));
            requestTicks = REQUEST_TIMEOUT_TICKS;
            updateControls();
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (openRow >= 0 && maxScroll() > 0 && inside(x, y, CONTROL_X, rowY(openRow), CONTROL_WIDTH,
                BUTTON_HEIGHT + 1 + optionsHeight())) {
            firstOption -= wheel.onMouseScroll(0, scrollY).y();
            updateControls();
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int previousRow = openRow;
        if (openRow >= 0) {
            if (maxScroll() > 0 && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && inside(event.x(), event.y(), SCROLL_X, optionsY(), SCROLL_WIDTH, optionsHeight())) {
                int height = thumbHeight();
                double offset = event.y() - topPos - optionsY() - height / 2.0;
                firstOption = (int) Math.round(offset * maxScroll() / (optionsHeight() - height));
                updateControls();
                return true;
            }
            if (!inside(event.x(), event.y(), CONTROL_X, rowY(openRow), CONTROL_WIDTH, BUTTON_HEIGHT + 1 + optionsHeight())) {
                boolean switching = Arrays.stream(pickers).anyMatch(picker -> picker.isMouseOver(event.x(), event.y()));
                closePicker();
                if (!switching) {
                    return true;
                }
            }
        }
        if (editingLocks && menu.getCarried().isEmpty() && minecraft.gameMode != null
                && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (var slot : menu.slots) {
                if (!WarehouseMenu.isStorageSlot(slot.index)) break;
                if (slot.isActive() && isHovering(slot.x, slot.y, 16, 16, event.x(), event.y())) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                            WarehouseMenu.lockButton(slot.index, !menu.storageSlotLocked(slot.index)));
                    return true;
                }
            }
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        if (previousRow >= 0 && openRow < 0 && pickers[previousRow].visible) {
            setFocused(pickers[previousRow]);
        }
        return handled;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (openRow >= 0) {
            if (event.isEscape()) {
                closePicker();
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_DOWN && getFocused() == options[VISIBLE_OPTIONS - 1] && firstOption < maxScroll()) {
                firstOption++;
                updateControls();
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_UP && getFocused() == options[0] && firstOption > 0) {
                firstOption--;
                updateControls();
                return true;
            }
        }
        if (editingLocks && event.isEscape()) {
            editingLocks = false;
            lockSlots.setMessage(lockButtonLabel());
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        return !inside(mouseX, mouseY, 0, -16, imageWidth, 184);
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= leftPos + x && mouseX < leftPos + x + width
                && mouseY >= topPos + y && mouseY < topPos + y + height;
    }

    private static net.minecraft.network.chat.MutableComponent tr(String name, Object... arguments) {
        return Component.translatable("clockwork_colonies.ui." + name, arguments);
    }
}
