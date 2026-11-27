
package net.sprocketgames.clockwork.colonies.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.sprocketgames.clockwork.colonies.TradeMenu;
import net.sprocketgames.clockwork.core.client.gui.ClockworkButton;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;
import net.sprocketgames.clockwork.core.client.gui.GuideTopic;
import net.sprocketgames.clockwork.core.client.gui.RenameHeaderScreen;
import org.jspecify.annotations.Nullable;

final class TradeScreen extends RenameHeaderScreen<TradeMenu> {
    private static final int WIDTH = 248;
    private static final int RESULTS = 9;
    private static final int SEARCH_WIDTH = 115;
    private static final int GHOST_X = (WIDTH - TradeMenu.EXPORT_SLOTS * 18) / 2;
    private static final int GRID_X = (WIDTH - RESULTS * 18) / 2;
    private @Nullable EditBox search;
    private @Nullable ClockworkButton previous;
    private @Nullable ClockworkButton next;
    private int selected = -1;
    private int page;
    private int panelHeight;
    private int inventoryY;
    private int ghostY;
    private int resultsY;
    private List<TradeMenu.Product> matches = List.of();
    private TradeMenu.@Nullable View shownView;

    TradeScreen(TradeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, 236);
    }

    @Override
    protected void init() {
        super.init();
        panelHeight = Math.clamp(height - 6, 199, 236);
        topPos = (height - panelHeight) / 2;
        inventoryY = panelHeight - 83;
        resultsY = inventoryY - 30;
        ghostY = Math.max(52, Math.min(74, resultsY - 37));
        menu.positionInventory(GRID_X, inventoryY);
        addGuideControl(leftPos + 8, topPos + 8, imageWidth - 16, GuideTopic.TOWN_HALL);
        var field = addRenderableWidget(new EditBox(font, leftPos + (imageWidth - SEARCH_WIDTH) / 2,
                topPos + resultsY - 17, SEARCH_WIDTH, 14, text("search")));
        field.setHint(text("search"));
        field.setMaxLength(80);
        field.setResponder(value -> {
            page = 0;
            updateChooser();
        });
        search = field;
        previous = addRenderableWidget(new ClockworkButton(leftPos + GRID_X - 22, topPos + resultsY, 19, 17,
                Component.literal("<"), button -> changePage(-1)));
        next = addRenderableWidget(new ClockworkButton(leftPos + GRID_X + RESULTS * 18 + 3, topPos + resultsY, 19, 17,
                Component.literal(">"), button -> changePage(1)));
        updateChooser();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (selected >= 0 && shownView != menu.view()) updateChooser();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        ClockworkUi.slice(graphics, "9slice_main_32", leftPos, topPos, imageWidth, panelHeight);
        ClockworkUi.header(graphics, font, title, "icon_bell_16", leftPos + 8, topPos + 8, imageWidth - 16);
        ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + 12, topPos + 36, imageWidth - 24, inventoryY - 44);
        ClockworkUi.playerInventoryFrame(graphics, leftPos + GRID_X, topPos + inventoryY);
        ClockworkUi.slots(graphics, menu.slots, leftPos, topPos);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var view = menu.view();
        int x = mouseX - leftPos;
        int y = mouseY - topPos;
        ClockworkUi.label(graphics, font, text("balance", view.credits()), 19, 42,
                panelHeight >= 215 ? 190 : 98, ClockworkUi.TEXT, false);
        var status = text(switch (view.status()) {
            case 2 -> "active";
            case 1 -> "needs_hauler";
            default -> "inactive";
        });
        ClockworkUi.label(graphics, font, status, panelHeight >= 215 ? 19 : 121, panelHeight >= 215 ? 53 : 42,
                panelHeight >= 215 ? 190 : 89, view.status() == 2 ? 0xffc1e7b1 : ClockworkUi.TEXT, false);
        boolean showPrices = selected < 0 && ghostY + 28 < inventoryY;
        boolean hasPrices = false;
        int priceY = ghostY + 20;
        for (int slot = 0; slot < TradeMenu.EXPORT_SLOTS; slot++) {
            int cell = GHOST_X + slot * 18;
            drawSlot(graphics, cell, ghostY);
            if (slot == selected) graphics.fill(cell, ghostY + 15, cell + 16, ghostY + 16, 0xff9cd8be);
            var id = view.exports().get(slot).orElse(null);
            var product = id == null ? null : product(id);
            if (id != null) {
                var stack = BuiltInRegistries.ITEM.getValue(id).getDefaultInstance();
                if (!stack.isEmpty()) graphics.fakeItem(stack, cell, ghostY);
                if (inside(x, y, cell, ghostY)) {
                    if (product == null) tooltip(graphics, mouseX, mouseY, stack.getHoverName(), text("unavailable"), text("edit_help"));
                    else productTooltip(graphics, mouseX, mouseY, product, true);
                }
            } else if (inside(x, y, cell, ghostY)) {
                tooltip(graphics, mouseX, mouseY, text("empty_help"));
            }
            if (showPrices && product != null) {
                var price = Component.literal(Integer.toString(product.credits()));
                graphics.text(font, price, cell + (16 - font.width(price)) / 2, priceY, ClockworkUi.TEXT, false);
                hasPrices = true;
            }
        }
        if (hasPrices) {
            ClockworkUi.label(graphics, font, text("price_label"), 19, priceY, GHOST_X - 24, ClockworkUi.TEXT, false);
        }
        if (selected >= 0) {
            for (int index = 0; index < RESULTS; index++) {
                int cell = GRID_X + index * 18;
                drawSlot(graphics, cell, resultsY);
                int entry = page * RESULTS + index;
                if (entry >= matches.size()) continue;
                var product = matches.get(entry);
                graphics.fakeItem(BuiltInRegistries.ITEM.getValue(product.item()).getDefaultInstance(), cell, resultsY);
                if (inside(x, y, cell, resultsY)) productTooltip(graphics, mouseX, mouseY, product, false);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x() - leftPos;
        double y = event.y() - topPos;
        for (int slot = 0; slot < TradeMenu.EXPORT_SLOTS; slot++) {
            if (!inside(x, y, GHOST_X + slot * 18, ghostY)) continue;
            if (event.button() == 1) {
                requestButton(TradeMenu.EXPORT_SLOTS + slot);
                if (selected == slot) hideChooser();
            } else if (event.button() == 0 && !menu.getCarried().isEmpty()) {
                requestButton(slot);
                hideChooser();
            } else if (event.button() == 0) {
                selected = slot;
                page = 0;
                if (search != null) {
                    search.setValue("");
                    updateChooser();
                    setFocused(search);
                }
            }
            return true;
        }
        if (selected >= 0 && event.button() == 0) {
            for (int index = 0; index < RESULTS; index++) {
                if (inside(x, y, GRID_X + index * 18, resultsY)) {
                    int entry = page * RESULTS + index;
                    if (entry < matches.size()) {
                        ClientPacketDistributor.sendToServer(new TradeMenu.Select(menu.containerId, selected, matches.get(entry).item()));
                        hideChooser();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (selected >= 0 && vertical != 0 && y >= topPos + ghostY && y < topPos + inventoryY) {
            changePage(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    private void updateChooser() {
        if (search == null || previous == null || next == null) return;
        boolean open = selected >= 0;
        search.visible = open;
        previous.visible = next.visible = open;
        if (!open) return;
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        var view = menu.view();
        shownView = view;
        matches = view.products().stream().filter(product -> {
            var id = product.item();
            if (view.exports().contains(java.util.Optional.of(id))
                    && !view.exports().get(selected).equals(java.util.Optional.of(id))) return false;
            var name = BuiltInRegistries.ITEM.getValue(id).getDefaultInstance().getHoverName().getString().toLowerCase(Locale.ROOT);
            return id.toString().contains(query) || name.contains(query);
        }).toList();
        page = Math.min(page, Math.max(0, (matches.size() - 1) / RESULTS));
        previous.active = page > 0;
        next.active = (page + 1) * RESULTS < matches.size();
    }

    private void changePage(int step) {
        page = Math.max(0, page + step);
        updateChooser();
    }

    private void hideChooser() {
        selected = -1;
        setFocused(null);
        updateChooser();
    }

    private void requestButton(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    private TradeMenu.@Nullable Product product(Identifier id) {
        return menu.view().products().stream().filter(product -> product.item().equals(id)).findFirst().orElse(null);
    }

    private void productTooltip(GuiGraphicsExtractor graphics, int x, int y, TradeMenu.Product product, boolean configured) {
        var item = BuiltInRegistries.ITEM.getValue(product.item()).getDefaultInstance();
        var lines = new ArrayList<>(List.of(item.getHoverName(), text(product.credits() == 1 ? "value_one" : "value", product.credits()),
                text(product.available() ? "produced_here" : "not_produced_here")));
        if (configured) lines.add(text("edit_help"));
        tooltip(graphics, x, y, lines.toArray(Component[]::new));
    }

    private void tooltip(GuiGraphicsExtractor graphics, int x, int y, Component... lines) {
        graphics.setTooltipForNextFrame(java.util.Arrays.stream(lines)
                .flatMap(line -> font.split(line, 205).stream()).toList(), x, y);
    }

    private static void drawSlot(GuiGraphicsExtractor graphics, int x, int y) {
        ClockworkUi.sprite(graphics, "item_slot_normal_18", x - 1, y - 1);
    }

    private static boolean inside(double x, double y, int left, int top) {
        return x >= left - 1 && x < left + 17 && y >= top - 1 && y < top + 17;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("clockwork_colonies.trade." + key, values);
    }
}
