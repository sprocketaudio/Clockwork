package net.sprocketgames.clockwork.colonies.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;

final class MineScreen extends ProducerScreen {
    MineScreen(WorkplaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractLabels(graphics, mouseX, mouseY);
        for (int index = WorkplaceMenu.MINE_FIRST_MACHINE; index < menu.kind().inventorySize; index++) {
            if (hoveringEmptySupply(index, mouseX, mouseY)) {
                Component hint = menu.getSlot(index).isActive() ? mineText("insert_machine")
                        : mineText("locked_slot", index - WorkplaceMenu.MINE_FIRST_MACHINE + 1);
                supplyTooltip(graphics, mouseX, mouseY, mineText("equipment"), hint);
            }
        }
    }

    private static MutableComponent mineText(String key, Object... args) {
        return tr("ui.mine." + key, args);
    }
}
