package net.sprocketgames.clockwork.colonies.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.colonies.FacilityName;
import net.sprocketgames.clockwork.core.client.gui.GuideTopic;
import net.sprocketgames.clockwork.core.client.gui.RenameHeaderScreen;

abstract class FacilityScreen<M extends AbstractContainerMenu & FacilityName.Menu> extends RenameHeaderScreen<M> {
    private static final int SLOT_HINT_TINT = 0xC099806A;
    private final int headerInset;
    private final int headerY;
    private final String icon;
    private final GuideTopic guideTopic;

    FacilityScreen(M menu, Inventory inventory, Component title, int width, int height, String icon, int headerInset, int headerY, String facility) {
        super(menu, inventory, title, width, height);
        this.icon = icon;
        this.headerInset = headerInset;
        this.headerY = headerY;
        this.guideTopic = GuideTopic.forPath(facility);
    }

    @Override
    protected void init() {
        super.init();
        addGuideControl(leftPos + headerInset, topPos + headerY, imageWidth - 2 * headerInset, guideTopic);
        var label = Component.translatable("clockwork_colonies.ui.rename_workplace");
        addRenameControls(leftPos + headerInset, topPos + headerY, imageWidth - 2 * headerInset,
                label, label, true, () -> menu.facilityName().title(title));
    }

    static void extractSlotHint(GuiGraphicsExtractor graphics, Slot slot, ItemStack icon) {
        graphics.fakeItem(icon, slot.x, slot.y);
        graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, SLOT_HINT_TINT);
    }

    protected final void extractFacilityHeader(GuiGraphicsExtractor graphics) {
        extractRenameHeader(graphics, menu.facilityName().title(title), icon,
                leftPos + headerInset, topPos + headerY, imageWidth - 2 * headerInset);
    }
}
