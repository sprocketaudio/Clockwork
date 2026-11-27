package net.sprocketgames.clockwork.core.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class ClockworkButton extends Button {
    private final int labelYOffset;

    public ClockworkButton(int x, int y, int width, Component message, OnPress action) {
        this(x, y, width, 20, message, action);
    }

    public ClockworkButton(int x, int y, int width, int height, Component message, OnPress action) {
        this(x, y, width, height, message, action, 0);
    }

    ClockworkButton(int x, int y, int width, int height, Component message, OnPress action, int labelYOffset) {
        super(x, y, width, height, message, action, DEFAULT_NARRATION);
        this.labelYOffset = labelYOffset;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var minecraft = Minecraft.getInstance();
        boolean keyboardFocused = isFocused() && minecraft.getLastInputType().isKeyboard();
        String state = !active ? "disabled" : keyboardFocused ? "selected" : isHovered() ? "hover" : "normal";
        ClockworkUi.button(graphics, "button_" + state + "_72x20", getX(), getY(), getWidth(), getHeight());
        var font = minecraft.font;
        int width = Math.min(getWidth() - 10, font.width(getMessage()));
        ClockworkUi.label(graphics, font, getMessage(), getX() + (getWidth() - width) / 2, getY() + (getHeight() - 8) / 2 + labelYOffset, width,
                active ? ClockworkUi.TEXT : ClockworkUi.MUTED);
    }
}
