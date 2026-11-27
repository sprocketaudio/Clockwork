package net.sprocketgames.clockwork.colonies.client;

import java.util.ArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.RepairStationMenu;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;

final class RepairStationScreen extends FacilityScreen<RepairStationMenu> {
    private static final ItemStack GEAR_HINT = new ItemStack(ColoniesContent.GEAR_ASSEMBLY.get());
    private static final ItemStack GREASE_HINT = new ItemStack(ColoniesContent.LUBRICANT.get());
    private static final int LEVEL_X = 20;
    private static final int LEVEL_Y = 58;
    private static final int PROGRESS_PANEL_Y = 38;
    private static final int SUPPLIES_PANEL_Y = 76;
    private static final int HEADING_COLOR = 0xffa1cabb;
    private static final int METER_X = 70;
    private static final int METER_WIDTH = 100;

    RepairStationScreen(RepairStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 192, RepairStationMenu.INVENTORY_Y + 85, "icon_cog_16", 8, 8, "repair_station");
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        ClockworkUi.slice(graphics, "9slice_main_32", leftPos, topPos, imageWidth, imageHeight);
        extractFacilityHeader(graphics);
        ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + 12, topPos + PROGRESS_PANEL_Y, imageWidth - 24, 34);
        ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + 12, topPos + SUPPLIES_PANEL_Y, imageWidth - 24, 54);
        ClockworkUi.playerInventoryFrame(graphics, leftPos + RepairStationMenu.INVENTORY_X, topPos + RepairStationMenu.INVENTORY_Y);
        ClockworkUi.slots(graphics, menu.slots, leftPos, topPos);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        sectionHeading(graphics, "progress_heading", PROGRESS_PANEL_Y + 7);
        sectionHeading(graphics, "supplies_heading", SUPPLIES_PANEL_Y + 7);
        var progress = menu.progress();
        var label = Component.translatable("clockwork_colonies.ui.level", progress.level());
        int meterY = LEVEL_Y - 2;
        ClockworkUi.label(graphics, font, label, LEVEL_X, LEVEL_Y, METER_X - LEVEL_X - 4, ClockworkUi.TEXT);
        ClockworkUi.experienceMeter(graphics, METER_X, meterY, progress.progress());
        int localX = mouseX - leftPos;
        int localY = mouseY - topPos;
        if (localX >= LEVEL_X && localX < METER_X + METER_WIDTH && localY >= meterY && localY < meterY + 10) {
            graphics.setTooltipForNextFrame(WorkplaceXpTooltip.repairStationLines(font, menu), mouseX, mouseY);
        }
        for (int index = 0; index < RepairStationMenu.SUPPLY_SLOTS; index++) {
            var slot = menu.getSlot(index);
            var count = Component.translatable("clockwork_colonies.ui.goods_count", slot.getItem().getCount(), menu.capacity(index));
            graphics.text(font, count, slot.x + (16 - font.width(count)) / 2, slot.y + 21, ClockworkUi.TEXT, false);
            if (!slot.hasItem()) {
                supplyHint(graphics, mouseX, mouseY, slot);
            }
        }
        int inventoryTitleY = RepairStationMenu.INVENTORY_Y - 16;
        ClockworkUi.label(graphics, font, playerInventoryTitle, 15, inventoryTitleY, 67, ClockworkUi.TEXT);
        ClockworkUi.sprite(graphics, "divider_96x3", 81, inventoryTitleY + 3);
    }

    private void sectionHeading(GuiGraphicsExtractor graphics, String key, int y) {
        var heading = Component.translatable("clockwork_colonies.repair." + key).withStyle(ChatFormatting.BOLD);
        ClockworkUi.label(graphics, font, heading, LEVEL_X, y, imageWidth - 2 * LEVEL_X, HEADING_COLOR, false);
    }

    private void supplyHint(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Slot slot) {
        boolean gears = slot.mayPlace(GEAR_HINT);
        var icon = gears ? GEAR_HINT : GREASE_HINT;
        extractSlotHint(graphics, slot, icon);
        int localX = mouseX - leftPos;
        int localY = mouseY - topPos;
        if (localX >= slot.x - 1 && localX < slot.x + 17 && localY >= slot.y - 1 && localY < slot.y + 17) {
            var hint = Component.translatable(gears ? "clockwork_colonies.repair.gears_help"
                    : "clockwork_colonies.repair.lubricant_help").withStyle(ChatFormatting.GRAY);
            var tooltip = new ArrayList<>(font.split(icon.getHoverName(), 195));
            tooltip.addAll(font.split(hint, 195));
            graphics.setTooltipForNextFrame(tooltip, mouseX, mouseY);
        }
    }
}
