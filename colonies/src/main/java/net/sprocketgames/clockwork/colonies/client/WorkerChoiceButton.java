package net.sprocketgames.clockwork.colonies.client;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;
import org.jspecify.annotations.Nullable;

final class WorkerChoiceButton extends Button {
    private final @Nullable BooleanSupplier expanded;

    WorkerChoiceButton(int x, int y, int width, int height, @Nullable BooleanSupplier expanded, Runnable press) {
        super(x, y, width, height, Component.empty(), button -> press.run(), DEFAULT_NARRATION);
        this.expanded = expanded;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var minecraft = Minecraft.getInstance();
        boolean highlighted = isHovered() || isFocused() && minecraft.getLastInputType().isKeyboard();
        String state = !active ? "disabled" : highlighted ? "hover" : "normal";
        int color = active ? ClockworkUi.TEXT : ClockworkUi.MUTED;
        int x = getX();
        int y = getY();
        ClockworkUi.button(graphics, "button_" + state + "_72x20", x, y, getWidth(), getHeight());
        ClockworkUi.label(graphics, minecraft.font, getMessage(), x + 6, y + (getHeight() - 8) / 2,
                getWidth() - (expanded == null ? 12 : 19), color);
        if (expanded != null) {
            boolean open = expanded.getAsBoolean();
            int center = x + getWidth() - 9;
            int top = y + 8;
            int direction = open ? -1 : 1;
            for (int row = 0; row < 3; row++) {
                int arrowY = top + (open ? 2 : 0) + direction * row;
                graphics.fill(center - 2 + row, arrowY, center + 3 - row, arrowY + 1, color);
            }
        }
    }
}
