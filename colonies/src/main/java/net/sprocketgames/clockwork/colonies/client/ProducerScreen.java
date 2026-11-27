package net.sprocketgames.clockwork.colonies.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.ScrollWheelHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.sprocketgames.clockwork.colonies.ProducerLayout;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.ForgeCatalog;
import net.sprocketgames.clockwork.colonies.GoodsView;
import net.sprocketgames.clockwork.colonies.HusbandryWork;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceProgressView;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.client.gui.ClockworkButton;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;
import net.sprocketgames.clockwork.core.golem.WorkplaceToolWear;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

abstract class ProducerScreen extends FacilityScreen<WorkplaceMenu> {
    private static final int SUPPLY_STATUS_Y = ProducerLayout.SUPPLY_Y + 31;
    // Fade the hint into the interior colour of the kit's normal slot sprite.
    private static final ItemStack PICKAXE_HINT = new ItemStack(Items.IRON_PICKAXE);
    private static final ItemStack HOE_HINT = new ItemStack(Items.IRON_HOE);
    private static final ItemStack AXE_HINT = new ItemStack(Items.IRON_AXE);
    private static final ItemStack TNT_HINT = new ItemStack(Items.TNT);
    private static final ItemStack CROP_HINT = new ItemStack(Items.WHEAT_SEEDS);
    private static final ItemStack SAPLING_HINT = new ItemStack(Items.OAK_SAPLING);
    private static final ItemStack BONE_MEAL_HINT = new ItemStack(Items.BONE_MEAL);
    private static final int OUTPUT_X = 18;
    private static final int OUTPUT_Y = ProducerLayout.PANEL_Y + ProducerLayout.PANEL_HEIGHT - 27;
    private static final int OUTPUT_LABEL_Y = OUTPUT_Y - 11;
    private static final int FOCUS_INDICATOR_WIDTH = 12;
    private static final int FOCUS_INDICATOR_PITCH = FOCUS_INDICATOR_WIDTH + 2;
    private static final int OUTPUT_SIZE = 18;
    private static final int OUTPUT_RIGHT = OUTPUT_X + 9 * OUTPUT_SIZE;
    private static final int OUTPUT_SCROLL_Y = OUTPUT_Y + OUTPUT_SIZE + 1;
    private static final int OUTPUT_SCROLL_HEIGHT = 6;
    private static final int WORKER_TEXT_X = ProducerLayout.WORKER_X + 8;
    private static final int WORKER_TEXT_WIDTH = ProducerLayout.WORKER_WIDTH - 16;
    private static final int SELECTOR_Y = 62;
    private static final int OPTIONS_Y = 83;
    private static final int OPTION_HEIGHT = 17;
    private static final int VISIBLE_WORKERS = 3;
    private static final int SCROLL_X = WORKER_TEXT_X + WORKER_TEXT_WIDTH - 5;
    private static final int SCROLL_HEIGHT = VISIBLE_WORKERS * OPTION_HEIGHT;
    private static final int WORKER_ACTION_Y = 83;
    private static final int GOODS_PANEL_Y = 105;
    private static final int GOODS_BUTTON_Y = 113;
    private static final int GOODS_BUTTON_WIDTH = 45;
    private static final int GOODS_GRID_Y = 60;
    private static final int GOODS_COLUMNS = 4;
    private static final int GOODS_ROWS = 2;
    private static final int GOODS_WARNING = 0xff92540c;

    private @Nullable WorkplaceView roster;
    private int firstWorker;
    private boolean choosingWorker;
    private WorkerChoiceButton candidate;
    private final WorkerChoiceButton[] workerOptions = new WorkerChoiceButton[VISIBLE_WORKERS];
    private final ScrollWheelHandler workerScroll = new ScrollWheelHandler();
    private ClockworkButton recover;
    private ClockworkButton goodsButton;
    private boolean goodsOpen;
    private int firstGoodsRow;
    private final ScrollWheelHandler goodsScroll = new ScrollWheelHandler();
    private @Nullable GoodsView shownGoods;
    private final List<OutputButton> materials = new ArrayList<>();
    private List<Component> focusNames = List.of();
    private Component outputValue = tr("ui.all_outputs");
    private List<WorkplaceView.Output> availableOutputs = List.of();
    private final ScrollWheelHandler outputScroll = new ScrollWheelHandler();
    private int firstOutput;
    private double outputScrollGrab = -1;

    ProducerScreen(WorkplaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ProducerLayout.WIDTH, ProducerLayout.HEIGHT, "icon_cog_16", 8, 8, menu.kind().getSerializedName());
    }

    @Override
    protected void init() {
        super.init();
        candidate = addRenderableWidget(new WorkerChoiceButton(leftPos + WORKER_TEXT_X, topPos + SELECTOR_Y, WORKER_TEXT_WIDTH,
                20, () -> choosingWorker,
                () -> setChoosingWorker(!choosingWorker)));
        for (int i = 0; i < workerOptions.length; i++) {
            int row = i;
            workerOptions[i] = addRenderableWidget(new WorkerChoiceButton(leftPos + WORKER_TEXT_X,
                    topPos + OPTIONS_Y + i * OPTION_HEIGHT, WORKER_TEXT_WIDTH, OPTION_HEIGHT, null,
                    () -> chooseWorker(firstWorker + row)));
        }
        recover = button(WORKER_TEXT_X, WORKER_ACTION_Y, WORKER_TEXT_WIDTH, tr("ui.recover"), () -> action(WorkplaceMenu.RECOVER));
        goodsButton = button(WORKER_TEXT_X, GOODS_BUTTON_Y, GOODS_BUTTON_WIDTH, tr("ui.goods"), this::toggleGoods);
        shownGoods = null;
        materials.clear();
        for (int index = 0; index < (OUTPUT_RIGHT - OUTPUT_X) / OUTPUT_SIZE; index++) {
            materials.add(addRenderableWidget(new OutputButton()));
        }
        updateView();
        showOutputs(firstOutput);
    }

    private ClockworkButton button(int x, int y, int width, Component label, Runnable press) {
        return addRenderableWidget(new ClockworkButton(leftPos + x, topPos + y, width, label, button -> press.run()));
    }

    private void action(int action) {
        if (roster != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, WorkplaceMenu.buttonId(roster.revision(), action));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (roster != menu.view()) {
            updateView();
        }
        if (shownGoods != menu.goods()) {
            shownGoods = menu.goods();
            firstGoodsRow = Math.min(firstGoodsRow, maxGoodsScroll());
            goodsButton.active = shownGoods.revision() >= 0;
            goodsButton.setTooltip(shownGoods.blocked() ? Tooltip.create(tr("ui.goods_blocked")) : null);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void updateView() {
        var previous = roster;
        roster = menu.view();
        var worker = roster == null ? null : roster.worker();
        candidate.visible = roster != null && !goodsOpen;
        candidate.active = roster != null && (worker != null || !roster.candidates().isEmpty());
        candidate.setMessage(worker == null ? tr("ui.choose_worker") : worker);
        candidate.setTooltip(worker == null ? null : Tooltip.create(worker));
        if (!candidate.active) {
            choosingWorker = false;
        }
        updateWorkerChoices();
        if (previous == null || roster == null || !previous.focuses().equals(roster.focuses())) {
            focusNames = roster == null ? List.of() : roster.focuses().stream()
                    .map(item -> item.getDefaultInstance().getHoverName()).toList();
            outputValue = tr(focusNames.isEmpty() ? "ui.all_outputs" : "ui.selected_outputs");
        }
        if (previous == null || roster == null || !previous.outputs().equals(roster.outputs())) {
            availableOutputs = roster == null ? List.of() : (menu.kind().usesPickaxe() || menu.kind().growsPlants())
                    ? roster.outputs() : roster.outputs().stream().filter(WorkplaceView.Output::usable).toList();
            showOutputs(firstOutput);
        }
    }

    private void focus(Optional<Item> item) {
        if (roster != null && roster == menu.view() && menu.getCarried().isEmpty()) {
            ClientPacketDistributor.sendToServer(new WorkplaceView.SelectFocus(menu.containerId, roster.revision(), item));
        }
    }

    private void showOutputs(int first) {
        firstOutput = Math.clamp(first, 0, maxOutputScroll());
        int visible = visibleOutputCount();
        for (int index = 0; index < materials.size(); index++) {
            int entry = firstOutput + index;
            var button = materials.get(index);
            button.setX(leftPos + OUTPUT_X + index * OUTPUT_SIZE);
            button.show(index < visible && entry < availableOutputs.size() ? availableOutputs.get(entry) : null);
        }
    }

    private int visibleOutputCount() {
        return (OUTPUT_RIGHT - OUTPUT_X) / OUTPUT_SIZE;
    }

    private int maxOutputScroll() {
        return Math.max(0, availableOutputs.size() - visibleOutputCount());
    }

    private int outputThumbWidth() {
        int width = OUTPUT_RIGHT - OUTPUT_X;
        return Math.max(12, width * visibleOutputCount() / availableOutputs.size());
    }

    private int outputThumbX(int thumbWidth) {
        return OUTPUT_X + (OUTPUT_RIGHT - OUTPUT_X - thumbWidth) * firstOutput / maxOutputScroll();
    }

    private void dragOutputs(double mouseX) {
        int travel = OUTPUT_RIGHT - OUTPUT_X - outputThumbWidth();
        double offset = mouseX - leftPos - OUTPUT_X - outputScrollGrab;
        showOutputs((int) Math.round(offset * maxOutputScroll() / travel));
    }

    private void extractOutputScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (maxOutputScroll() == 0) return;
        int bottom = OUTPUT_SCROLL_Y + OUTPUT_SCROLL_HEIGHT;
        int thumbWidth = outputThumbWidth();
        graphics.fill(OUTPUT_X, OUTPUT_SCROLL_Y, OUTPUT_RIGHT, bottom, ClockworkUi.SECONDARY_INK);
        ClockworkUi.scrollThumb(graphics, outputThumbX(thumbWidth), OUTPUT_SCROLL_Y, thumbWidth, OUTPUT_SCROLL_HEIGHT,
                inside(mouseX, mouseY, OUTPUT_X, OUTPUT_SCROLL_Y, OUTPUT_RIGHT - OUTPUT_X, OUTPUT_SCROLL_HEIGHT), outputScrollGrab >= 0);
    }

    private void setChoosingWorker(boolean open) {
        choosingWorker = open;
        if (open) {
            firstWorker = 0;
        }
        updateWorkerChoices();
    }

    private void updateWorkerChoices() {
        firstWorker = Math.clamp(firstWorker, 0, maxWorkerScroll());
        candidate.visible = roster != null && !goodsOpen;
        goodsButton.visible = roster != null && !choosingWorker;
        recover.visible = roster != null && roster.recovery() && !choosingWorker && !goodsOpen;
        for (int i = 0; i < workerOptions.length; i++) {
            var option = workerOptions[i];
            int index = firstWorker + i;
            option.visible = choosingWorker && index < workerCount();
            if (option.visible) {
                option.setWidth(WORKER_TEXT_WIDTH - (maxWorkerScroll() > 0 ? 8 : 0));
                option.setMessage(index == 0 ? tr("ui.worker_none") : roster.candidates().get(index - 1).name());
                option.setTooltip(index == 0 ? null : Tooltip.create(candidateDetails(index - 1)));
            }
        }
    }

    private int workerCount() {
        return roster == null ? 0 : 1 + (roster.worker() == null ? roster.candidates().size() : 0);
    }

    private int maxWorkerScroll() {
        return Math.max(0, workerCount() - VISIBLE_WORKERS);
    }

    private void scrollWorkers(int first) {
        int next = Math.clamp(first, 0, maxWorkerScroll());
        if (next != firstWorker) {
            firstWorker = next;
            updateWorkerChoices();
        }
    }

    private int workerScrollThumbHeight() {
        return Math.max(8, SCROLL_HEIGHT * VISIBLE_WORKERS / workerCount());
    }

    private void chooseWorker(int index) {
        if (roster != menu.view()) {
            updateView();
            return;
        }
        if (roster == null) {
            return;
        }
        if (index != 0) {
            var worker = roster.candidates().get(index - 1);
            ClientPacketDistributor.sendToServer(new WorkplaceView.AssignWorker(menu.containerId, roster.revision(), worker.id()));
        } else if (roster.worker() != null) {
            action(WorkplaceMenu.RELEASE);
        }
        setChoosingWorker(false);
        if (minecraft.getLastInputType().isKeyboard()) {
            setFocused(candidate);
        }
    }

    private Component candidateDetails(int index) {
        var chosen = roster.candidates().get(index);
        var pos = chosen.position();
        return tr("ui.candidate_tooltip", chosen.name(), pos.getX(), pos.getY(), pos.getZ());
    }

    private void toggleGoods() {
        goodsOpen = !goodsOpen;
        if (goodsOpen) firstGoodsRow = 0;
        updateWorkerChoices();
    }

    private int maxGoodsScroll() {
        return shownGoods == null ? 0 : Math.max(0, Math.ceilDiv(shownGoods.stacks().size(), GOODS_COLUMNS) - GOODS_ROWS);
    }

    private boolean overGoodsGrid(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, WORKER_TEXT_X, GOODS_GRID_Y, GOODS_COLUMNS * OUTPUT_SIZE, GOODS_ROWS * OUTPUT_SIZE);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (goodsOpen && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && overGoodsGrid(event.x(), event.y())) {
            int column = (int) (event.x() - leftPos - WORKER_TEXT_X) / OUTPUT_SIZE;
            int row = (int) (event.y() - topPos - GOODS_GRID_Y) / OUTPUT_SIZE;
            int index = (firstGoodsRow + row) * GOODS_COLUMNS + column;
            if (shownGoods != null && index < shownGoods.stacks().size() && menu.getCarried().isEmpty() && !doubleClick) {
                ClientPacketDistributor.sendToServer(new GoodsView.Take(menu.containerId, shownGoods.revision(), index));
            }
            return true;
        }
        boolean wasChoosing = choosingWorker;
        if (wasChoosing && maxWorkerScroll() > 0 && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && inside(event.x(), event.y(), SCROLL_X, OPTIONS_Y, 5, SCROLL_HEIGHT)) {
            int thumbHeight = workerScrollThumbHeight();
            double offset = event.y() - topPos - OPTIONS_Y - thumbHeight / 2.0;
            scrollWorkers((int) Math.round(offset * maxWorkerScroll() / (SCROLL_HEIGHT - thumbHeight)));
            return true;
        }
        if (wasChoosing && !inside(event.x(), event.y(), WORKER_TEXT_X, SELECTOR_Y, WORKER_TEXT_WIDTH,
                OPTIONS_Y - SELECTOR_Y + Math.min(workerCount(), VISIBLE_WORKERS) * OPTION_HEIGHT)) {
            setChoosingWorker(false);
            setFocused(candidate);
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && maxOutputScroll() > 0
                && menu.getCarried().isEmpty() && !isQuickCrafting
                && inside(event.x(), event.y(), OUTPUT_X, OUTPUT_SCROLL_Y, OUTPUT_RIGHT - OUTPUT_X, OUTPUT_SCROLL_HEIGHT)) {
            int thumbWidth = outputThumbWidth();
            double offset = event.x() - leftPos - outputThumbX(thumbWidth);
            boolean onThumb = offset >= 0 && offset < thumbWidth;
            outputScrollGrab = onThumb ? offset : thumbWidth / 2.0;
            if (!onThumb) dragOutputs(event.x());
            return true;
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        if (wasChoosing && !choosingWorker && candidate.visible) {
            setFocused(candidate);
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && outputScrollGrab >= 0) {
            if (maxOutputScroll() > 0) dragOutputs(event.x());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && outputScrollGrab >= 0) {
            outputScrollGrab = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (goodsOpen && maxGoodsScroll() > 0 && overGoodsGrid(mouseX, mouseY)) {
            firstGoodsRow = Math.clamp(firstGoodsRow - goodsScroll.onMouseScroll(0, scrollY).y(), 0, maxGoodsScroll());
            return true;
        }
        if (choosingWorker && maxWorkerScroll() > 0
                && inside(mouseX, mouseY, WORKER_TEXT_X, SELECTOR_Y, WORKER_TEXT_WIDTH, OPTIONS_Y - SELECTOR_Y + SCROLL_HEIGHT)) {
            scrollWorkers(firstWorker - workerScroll.onMouseScroll(0, scrollY).y());
            return true;
        }
        if (maxOutputScroll() > 0 && (scrollX != 0 || scrollY != 0)
                && inside(mouseX, mouseY, OUTPUT_X, OUTPUT_Y, OUTPUT_RIGHT - OUTPUT_X, OUTPUT_SIZE + OUTPUT_SCROLL_HEIGHT + 1)) {
            var steps = outputScroll.onMouseScroll(scrollX, scrollY);
            showOutputs(firstOutput + (scrollX != 0 ? steps.x() : -steps.y()));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (goodsOpen && event.isEscape()) {
            toggleGoods();
            setFocused(goodsButton);
            return true;
        }
        if (choosingWorker && event.isEscape()) {
            setChoosingWorker(false);
            setFocused(candidate);
            return true;
        }
        if (choosingWorker && event.key() == GLFW.GLFW_KEY_DOWN
                && getFocused() == workerOptions[VISIBLE_WORKERS - 1] && firstWorker < maxWorkerScroll()) {
            scrollWorkers(firstWorker + 1);
            return true;
        }
        if (choosingWorker && event.key() == GLFW.GLFW_KEY_UP && getFocused() == workerOptions[0] && firstWorker > 0) {
            scrollWorkers(firstWorker - 1);
            return true;
        }
        if (!choosingWorker && event.key() == GLFW.GLFW_KEY_LEFT && getFocused() == materials.getFirst() && firstOutput > 0) {
            showOutputs(firstOutput - 1);
            return true;
        }
        if (!choosingWorker && event.key() == GLFW.GLFW_KEY_RIGHT && firstOutput < maxOutputScroll()
                && getFocused() == materials.get(visibleOutputCount() - 1)) {
            showOutputs(firstOutput + 1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        ClockworkUi.slice(graphics, "9slice_main_32", leftPos, topPos, imageWidth, imageHeight);
        extractFacilityHeader(graphics);
        ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + ProducerLayout.EQUIPMENT_X, topPos + ProducerLayout.PANEL_Y,
                ProducerLayout.EQUIPMENT_WIDTH, ProducerLayout.PANEL_HEIGHT);
        ClockworkUi.slice(graphics, "9slice_inset_24", leftPos + ProducerLayout.WORKER_X, topPos + ProducerLayout.PANEL_Y,
                ProducerLayout.WORKER_WIDTH, choosingWorker ? ProducerLayout.PANEL_HEIGHT : GOODS_PANEL_Y - ProducerLayout.PANEL_Y - 4);
        if (!choosingWorker) {
            ClockworkUi.slice(graphics, "9slice_inset_24", leftPos + ProducerLayout.WORKER_X, topPos + GOODS_PANEL_Y,
                    ProducerLayout.WORKER_WIDTH, ProducerLayout.PANEL_Y + ProducerLayout.PANEL_HEIGHT - GOODS_PANEL_Y);
        }
        int supplies = menu.kind().inventorySize;
        for (int index = 0; index < supplies; index++) {
            var slot = menu.getSlot(index);
            if (index == menu.kind().secondPlantingSlot() && !slot.isActive()) {
                continue;
            }
            ClockworkUi.sprite(graphics, slot.isActive() ? "item_slot_normal_18" : "item_slot_disabled_18",
                    leftPos + slot.x - 1, topPos + slot.y - 1);
        }
        ClockworkUi.playerInventoryFrame(graphics, leftPos + ProducerLayout.INVENTORY_X, topPos + ProducerLayout.INVENTORY_Y);
        ClockworkUi.slots(graphics, menu.slots.subList(supplies, menu.slots.size()), leftPos, topPos);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        label(graphics, playerInventoryTitle, ProducerLayout.INVENTORY_X, 144, 60, ClockworkUi.TEXT);
        ClockworkUi.sprite(graphics, "divider_96x3", ProducerLayout.INVENTORY_X + 64, 147);
        extractSupplies(graphics, mouseX, mouseY);
        graphics.text(font, tr(goodsOpen ? "ui.goods" : "ui.worker"), WORKER_TEXT_X, ProducerLayout.PANEL_LABEL_Y, ClockworkUi.INK, false);
        if (roster == null) {
            label(graphics, tr("ui.loading"), 20, SUPPLY_STATUS_Y, 150, ClockworkUi.MUTED);
            return;
        }
        extractExperience(graphics, roster.progress(), mouseX, mouseY);
        extractProduction(graphics, mouseX, mouseY);
        if (choosingWorker && maxWorkerScroll() > 0) {
            int thumbHeight = workerScrollThumbHeight();
            int thumbY = OPTIONS_Y + (SCROLL_HEIGHT - thumbHeight) * firstWorker / maxWorkerScroll();
            graphics.fill(SCROLL_X, OPTIONS_Y, SCROLL_X + 5, OPTIONS_Y + SCROLL_HEIGHT, ClockworkUi.SECONDARY_INK);
            graphics.fill(SCROLL_X + 1, thumbY, SCROLL_X + 4, thumbY + thumbHeight, ClockworkUi.MUTED);
        }
        if (!goodsOpen && !recover.visible && roster.worker() == null && roster.candidates().isEmpty()) {
            graphics.textWithWordWrap(font, tr("ui.no_free_golems"), WORKER_TEXT_X, OPTIONS_Y + 4,
                    WORKER_TEXT_WIDTH, ClockworkUi.SECONDARY_INK, false);
        }
        if (!choosingWorker && shownGoods != null && shownGoods.revision() >= 0) {
            var count = tr("ui.goods_count", shownGoods.count(), GoodsView.CAPACITY);
            int x = WORKER_TEXT_X + WORKER_TEXT_WIDTH - font.width(count);
            graphics.text(font, count, x, GOODS_BUTTON_Y + 6, shownGoods.blocked() ? GOODS_WARNING : ClockworkUi.INK, false);
            if (goodsOpen) extractGoods(graphics, mouseX, mouseY);
        }
    }

    private void extractGoods(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var stacks = shownGoods.stacks();
        if (stacks.isEmpty()) {
            graphics.text(font, tr("ui.goods_empty"), WORKER_TEXT_X, GOODS_GRID_Y + 6, ClockworkUi.SECONDARY_INK, false);
            return;
        }
        for (int row = 0; row < GOODS_ROWS; row++) {
            for (int column = 0; column < GOODS_COLUMNS; column++) {
                int x = WORKER_TEXT_X + column * OUTPUT_SIZE;
                int y = GOODS_GRID_Y + row * OUTPUT_SIZE;
                ClockworkUi.sprite(graphics, "item_slot_normal_18", x, y);
                int index = (firstGoodsRow + row) * GOODS_COLUMNS + column;
                if (index >= stacks.size()) continue;
                var item = stacks.get(index);
                graphics.item(item, x + 1, y + 1);
                graphics.itemDecorations(font, item, x + 1, y + 1);
                if (inside(mouseX, mouseY, x, y, OUTPUT_SIZE, OUTPUT_SIZE)) {
                    graphics.setTooltipForNextFrame(List.of(item.getHoverName().getVisualOrderText(),
                            tr("ui.goods_take").getVisualOrderText()), mouseX, mouseY);
                }
            }
        }
        if (maxGoodsScroll() > 0) {
            int x = WORKER_TEXT_X + GOODS_COLUMNS * OUTPUT_SIZE + 3;
            int height = GOODS_ROWS * OUTPUT_SIZE;
            int thumb = Math.max(6, height * GOODS_ROWS / Math.ceilDiv(stacks.size(), GOODS_COLUMNS));
            graphics.fill(x, GOODS_GRID_Y, x + 5, GOODS_GRID_Y + height, ClockworkUi.SECONDARY_INK);
            int y = GOODS_GRID_Y + (height - thumb) * firstGoodsRow / maxGoodsScroll();
            ClockworkUi.scrollThumb(graphics, x, y, 5, thumb, false, false);
        }
    }

    private void extractSupplies(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        switch (menu.kind()) {
            case MINE, QUARRY -> {
                supply(graphics, mouseX, mouseY, 0, PICKAXE_HINT, "ui.pickaxe", "ui.supply_pickaxe");
                supply(graphics, mouseX, mouseY, 1, TNT_HINT, "ui.tnt", "ui.tnt_hint");
            }
            case FARM, LUMBERYARD -> {
                boolean farm = menu.kind() == FacilityKind.FARM;
                supply(graphics, mouseX, mouseY, menu.kind().growerToolSlot(), farm ? HOE_HINT : AXE_HINT,
                        farm ? "ui.hoe" : "ui.axe", farm ? "jade.grower.needs_hoe" : "jade.grower.needs_axe");
                String hint = farm ? "ui.supply_crop" : "ui.supply_sapling";
                ItemStack icon = farm ? CROP_HINT : SAPLING_HINT;
                supply(graphics, mouseX, mouseY, 0, icon, farm ? "ui.crop" : "ui.sapling", hint);
                int second = menu.kind().secondPlantingSlot();
                supply(graphics, mouseX, mouseY, second, icon, farm ? "ui.crop_2" : "ui.sapling_2", hint);
                supply(graphics, mouseX, mouseY, menu.kind().boneMealSlot(), BONE_MEAL_HINT, "ui.bone_meal", "ui.supply_boost");
            }
            case FORGE -> {
                supply(graphics, mouseX, mouseY, ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL), "ui.forge_fuel", "ui.forge_fuel_hint");
                for (int slot = ForgeCatalog.FIRST_INPUT; slot < ForgeCatalog.BLAZE_SLOT; slot++) {
                    int focusIndex = slot - ForgeCatalog.FIRST_INPUT;
                    var icon = roster != null && focusIndex < roster.focusInputs().size()
                            ? roster.focusInputs().get(focusIndex).map(Item::getDefaultInstance).orElse(ItemStack.EMPTY)
                            : ItemStack.EMPTY;
                    supply(graphics, mouseX, mouseY, slot, icon, "ui.forge_input", "ui.forge_input_hint");
                }
                supply(graphics, mouseX, mouseY, ForgeCatalog.BLAZE_SLOT, new ItemStack(Items.BLAZE_POWDER),
                        "ui.forge_blaze", "ui.forge_blaze_hint");
            }
            case HUSBANDRY -> {
                var animal = new ItemStack(Items.EGG);
                supply(graphics, mouseX, mouseY, HusbandryWork.FIRST_ANIMAL,
                        animal, "ui.husbandry_animal", "ui.husbandry_animal_hint");
                int second = HusbandryWork.SECOND_ANIMAL;
                supply(graphics, mouseX, mouseY, second, animal, "ui.husbandry_second", "ui.husbandry_animal_hint");
                if (!menu.getSlot(second).isActive() && hoveringEmptySupply(second, mouseX, mouseY)) {
                    supplyTooltip(graphics, mouseX, mouseY, tr("ui.husbandry_second"), tr("ui.husbandry_locked"));
                }
                supply(graphics, mouseX, mouseY, HusbandryWork.FEED,
                        new ItemStack(ColoniesContent.ANIMAL_FEED.get()),
                        "ui.husbandry_feed", "ui.husbandry_feed_hint");
            }
            default -> { }
        }
    }

    private void supply(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int index,
                        ItemStack icon, String name, String hint) {
        var slot = menu.getSlot(index);
        if (!slot.isActive() || slot.hasItem()) {
            return;
        }
        if (!icon.isEmpty()) extractSlotHint(graphics, slot, icon);
        if (hoveringEmptySupply(index, mouseX, mouseY)) {
            supplyTooltip(graphics, mouseX, mouseY, tr(name), supplyHint(index, hint));
        }
    }

    private Component supplyHint(int index, String hint) {
        if (isBoostSlot(index)) return boostHint(hint);
        if (isBlazeSlot(index)) return tr(hint, menu.boostSpeedPercent());
        if (index == menu.kind().growerToolSlot() || (index == 0 && menu.kind().usesPickaxe())) {
            return tr(hint).withStyle(ChatFormatting.GOLD);
        }
        return tr(hint);
    }

    private boolean isBlazeSlot(int index) {
        return menu.kind() == FacilityKind.FORGE && index == ForgeCatalog.BLAZE_SLOT;
    }

    private boolean isBoostSlot(int index) {
        return (menu.kind().usesPickaxe() && index == 1)
                || (menu.kind().growsPlants() && index == menu.kind().boneMealSlot())
                || (menu.kind() == FacilityKind.HUSBANDRY && index == HusbandryWork.FEED);
    }

    private Component boostHint(String key) {
        return tr(key, menu.boostSecondsPerItem(), menu.remainingBoostSeconds(), menu.boostSpeedPercent());
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot == null) return lines;
        if (hoveredSlot.index == menu.kind().workplaceToolSlot()) {
            var result = new ArrayList<>(lines);
            result.add(tr("ui.tool_wear_progress", WorkplaceToolWear.cyclesUntilWear(stack)).withStyle(ChatFormatting.GRAY));
            return result;
        }
        if (!isBoostSlot(hoveredSlot.index) && !isBlazeSlot(hoveredSlot.index)) return lines;
        var result = new ArrayList<>(lines);
        String hint = switch (menu.kind()) {
            case MINE, QUARRY -> "ui.tnt_hint";
            case HUSBANDRY -> "ui.husbandry_feed_hint";
            case FORGE -> "ui.forge_blaze_hint";
            default -> "ui.supply_boost";
        };
        result.add(supplyHint(hoveredSlot.index, hint).copy().withStyle(ChatFormatting.GRAY));
        return result;
    }

    protected final void supplyTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Component name, Component hint) {
        var lines = new ArrayList<>(font.split(name, 185));
        lines.addAll(font.split(hint.copy().withStyle(ChatFormatting.GRAY), 185));
        graphics.setTooltipForNextFrame(lines, mouseX, mouseY);
    }

    protected final boolean hoveringEmptySupply(int index, int mouseX, int mouseY) {
        var slot = menu.getSlot(index);
        return !slot.hasItem() && inside(mouseX, mouseY, slot.x - 1, slot.y - 1, 18, 18);
    }

    private void extractProduction(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        extractOutputScrollbar(graphics, mouseX, mouseY);
        var kind = menu.kind();
        var progress = roster.progress();
        int level = progress.level();
        int indicatorWidth = FOCUS_INDICATOR_WIDTH + (level - 1) * FOCUS_INDICATOR_PITCH;
        int indicatorX = ProducerLayout.SUPPLY_RIGHT_EDGE - indicatorWidth;
        int indicatorY = OUTPUT_LABEL_Y - 2;
        int textWidth = indicatorX - 25;
        var title = tr("ui.output");
        int titleWidth = Math.min(textWidth, font.width(title));
        label(graphics, title, 20, OUTPUT_LABEL_Y, titleWidth, ClockworkUi.GREEN);
        if (inside(mouseX, mouseY, 20, OUTPUT_LABEL_Y, titleWidth, 9)) {
            var hint = tr(kind == FacilityKind.FORGE ? "ui.forge_focus_help" : "ui.output_focus_help", level);
            graphics.setTooltipForNextFrame(font.split(hint, 185), mouseX, mouseY);
        }
        int valueX = 20 + titleWidth + 4;
        int valueWidth = textWidth - titleWidth - 4;
        if (valueWidth > 0) {
            label(graphics, outputValue, valueX, OUTPUT_LABEL_Y, valueWidth, ClockworkUi.GREEN);
            if (!focusNames.isEmpty() && inside(mouseX, mouseY, valueX, OUTPUT_LABEL_Y,
                    Math.min(valueWidth, font.width(outputValue)), 9)) {
                graphics.setTooltipForNextFrame(focusNames.stream().map(Component::getVisualOrderText).toList(), mouseX, mouseY);
            }
        }
        for (int index = 0; index < level; index++) {
            String sprite = index < focusNames.size() ? "checkbox_checked_12" : "checkbox_empty_12";
            ClockworkUi.sprite(graphics, sprite, indicatorX + FOCUS_INDICATOR_PITCH * index, indicatorY);
        }
        if (inside(mouseX, mouseY, indicatorX, indicatorY, indicatorWidth, FOCUS_INDICATOR_WIDTH)) {
            var hint = tr(progress.isMaxLevel() ? "ui.focus_slots_max" : "ui.focus_slots_upgrade");
            graphics.setTooltipForNextFrame(font.split(hint, 185), mouseX, mouseY);
        }
        if (availableOutputs.isEmpty()) {
            label(graphics, tr("ui.no_outputs"), 20, OUTPUT_Y + 2, 156, ClockworkUi.MUTED);
        }
    }

    private void extractExperience(GuiGraphicsExtractor graphics, WorkplaceProgressView progress, int mouseX, int mouseY) {
        var level = tr("ui.level", progress.level());
        int levelWidth = Math.min(50, font.width(level));
        label(graphics, level, 20, SUPPLY_STATUS_Y, levelWidth, ClockworkUi.TEXT);
        // The track's last pixel is a dark outline beyond the visible right rim.
        int meterX = ProducerLayout.SUPPLY_RIGHT_EDGE - ProducerLayout.XP_METER_WIDTH + 1;
        int meterY = SUPPLY_STATUS_Y - 2;
        ClockworkUi.experienceMeter(graphics, meterX, meterY, progress.progress());
        if (inside(mouseX, mouseY, 20, meterY, meterX + ProducerLayout.XP_METER_WIDTH - 20, 10)) {
            graphics.setTooltipForNextFrame(WorkplaceXpTooltip.lines(font, menu.kind(), progress), mouseX, mouseY);
        }
    }

    protected final boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        double localX = mouseX - leftPos;
        double localY = mouseY - topPos;
        return localX >= x && localY >= y && localX < x + width && localY < y + height;
    }

    protected final void label(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
        ClockworkUi.label(graphics, font, text, x, y, width, color);
    }

    protected static net.minecraft.network.chat.MutableComponent tr(String key, Object... args) {
        return Component.translatable("clockwork_colonies." + key, args);
    }

    private final class OutputButton extends Button {
        private WorkplaceView.@Nullable Output output;
        private ItemStack icon = ItemStack.EMPTY;

        OutputButton() {
            super(leftPos, topPos + OUTPUT_Y, 18, 18, Component.empty(),
                    button -> ((OutputButton) button).select(), DEFAULT_NARRATION);
        }

        void show(WorkplaceView.@Nullable Output output) {
            this.output = output;
            visible = output != null;
            active = output != null && output.usable();
            icon = output == null ? ItemStack.EMPTY : new ItemStack(output.item(), output.count());
            if (output != null) {
                setMessage(icon.getHoverName());
                var tip = icon.getHoverName().copy();
                if (!output.usable()) {
                    var kind = menu.kind();
                    var requirement = kind.growsPlants() ? tr(kind == FacilityKind.FARM ? "jade.grower.needs_hoe" : "jade.grower.needs_axe")
                            : output.requiredTool().map(pickaxe -> tr("ui.output_needs_pickaxe_tier", pickaxe.getDefaultInstance().getHoverName()))
                                    .orElseGet(() -> tr("ui.output_needs_pickaxe"));
                    tip.append("\n").append(requirement.withStyle(kind.growsPlants() ? ChatFormatting.GOLD : ChatFormatting.RED));
                } else {
                    tip.append("\n").append(tr("ui.focus_hint").withStyle(ChatFormatting.GRAY))
                            .append("\n").append(tr("ui.clear_focus_hint").withStyle(ChatFormatting.GRAY));
                }
                setTooltip(Tooltip.create(tip));
            }
        }

        private void select() {
            if (output != null) {
                focus(Optional.of(output.item()));
            }
        }

        @Override
        protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
            return super.isValidClickButton(buttonInfo) || buttonInfo.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (roster != null && output != null && roster.focuses().contains(output.item())) {
                    select();
                }
            } else {
                super.onClick(event, doubleClick);
            }
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            if (output == null) {
                return;
            }
            if (roster != null && roster.focuses().contains(output.item())) {
                ClockworkUi.sprite(graphics, "item_slot_selected_18", getX(), getY());
            } else if (isFocused() && minecraft.getLastInputType().isKeyboard()) {
                ClockworkUi.sprite(graphics, "item_slot_normal_18", getX(), getY());
            }
            graphics.item(icon, getX() + 1, getY() + 1);
            if (!output.usable()) {
                int x = getX() + 10;
                int y = getY() + 1;
                graphics.fill(x - 1, y - 1, x + 8, y + 8, 0xEE402522);
                for (int pixel = 0; pixel < 7; pixel++) {
                    graphics.fill(x + pixel, y + pixel, x + pixel + 1, y + pixel + 1, 0xFFFF6666);
                    graphics.fill(x + 6 - pixel, y + pixel, x + 7 - pixel, y + pixel + 1, 0xFFFF6666);
                }
            }
            if (icon.getCount() > 1) {
                graphics.itemDecorations(font, icon, getX() + 1, getY() + 1);
            }
        }
    }

}
