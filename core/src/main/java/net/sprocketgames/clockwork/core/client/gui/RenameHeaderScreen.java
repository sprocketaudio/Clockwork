package net.sprocketgames.clockwork.core.client.gui;

import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.sprocketgames.clockwork.core.menu.MenuRename;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

public abstract class RenameHeaderScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    private static final int NAME_Y_OFFSET = 2;
    private static final int CONTROL_Y_OFFSET = 3;
    private @Nullable EditBox nameField;
    private @Nullable Button renameButton;
    private String initialName = "";
    private int guideInset;

    protected final void addGuideControl(int x, int y, int width, GuideTopic topic) {
        guideInset = 18;
        addRenderableWidget(GuideAccess.button(x + width - 21, y + CONTROL_Y_OFFSET, topic));
    }

    protected RenameHeaderScreen(M menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }

    protected final void addRenameControls(int x, int y, int width, Component label, Component restricted,
                                           boolean editable, Supplier<Component> currentName) {
        var button = addRenderableWidget(new Button(Button.builder(label, pressed -> startEditing(currentName))
                .bounds(x + width - 21 - guideInset, y + CONTROL_Y_OFFSET, 16, 16)) {
            @Override
            protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                ClockworkUi.sprite(graphics, "button_edit_16", getX(), getY());
                if (!active || isHoveredOrFocused()) {
                    graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), active ? 0x32ffffff : 0x66000000);
                }
            }
        });
        button.active = editable;
        renameButton = button;
        button.setTooltip(Tooltip.create(editable ? label : restricted));
        if (editable) {
            var previous = nameField;
            nameField = addRenderableWidget(new EditBox(font, x + 30, y + 7 + NAME_Y_OFFSET, width - 57 - guideInset, 10, previous, label));
            nameField.setMaxLength(AnvilMenu.MAX_NAME_LENGTH);
            nameField.setBordered(false);
            nameField.setTextColor(ClockworkUi.TEXT);
            nameField.setHint(Component.translatable("clockwork_core.golem.rename_hint"));
            nameField.visible = previous != null && previous.visible;
            if (nameField.visible) {
                setFocused(nameField);
            }
        }
    }

    private void startEditing(Supplier<Component> currentName) {
        var field = nameField;
        if (field == null) {
            return;
        }
        if (!field.visible) {
            field.setValue(currentName.get().getString());
            initialName = field.getValue();
            field.setCursorPosition(field.getValue().length());
            field.setHighlightPos(0);
        }
        field.visible = true;
        setFocused(field);
    }

    protected final void extractRenameHeader(GuiGraphicsExtractor graphics, Component title, String icon, int x, int y, int width) {
        boolean editing = nameField != null && nameField.visible;
        ClockworkUi.header(graphics, font, editing ? Component.empty() : title, icon, x, y, width, 17 + guideInset, NAME_Y_OFFSET);
        if (editing) {
            ClockworkUi.slice(graphics, "9slice_dark_24", x + 28, y + 4, width - 52 - guideInset, 18);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean handled = super.mouseClicked(event, doubleClick);
        if (nameField != null && nameField.visible && getFocused() == renameButton) {
            setFocused(nameField);
        }
        return handled;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        var field = nameField;
        if (field == null || !field.visible || !field.isFocused()) {
            return super.keyPressed(event);
        }
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            if (!field.getValue().equals(initialName)) {
                ClientPacketDistributor.sendToServer(new MenuRename(menu.containerId, field.getValue()));
            }
        } else if (!event.isEscape()) {
            field.keyPressed(event);
            return true;
        }
        field.visible = false;
        setFocused(null);
        return true;
    }
}
