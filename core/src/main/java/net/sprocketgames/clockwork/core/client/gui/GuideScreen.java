package net.sprocketgames.clockwork.core.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class GuideScreen extends Screen {
    private static final int ROW_HEIGHT = 29;
    private static final int LABEL_PADDING = 8;
    private static final int LINE_HEIGHT = 11;
    private static final int TRACK_WIDTH = 9;

    private final @Nullable Screen previous;
    private final boolean colonies = GuideTopic.hasColonies();
    private final List<GuideTopic> topics = GuideTopic.available(colonies);
    private final List<Line> lines = new ArrayList<>();
    private List<List<FormattedCharSequence>> navigationLabels = List.of();
    private final Scroll navigation = new Scroll();
    private final Scroll reading = new Scroll();
    private @Nullable Scroll dragging;
    private GuideTopic selected;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    GuideScreen(@Nullable Screen previous, GuideTopic topic) {
        super(Component.translatable("clockwork_core.guide.title"));
        this.previous = previous;
        selected = topics.contains(topic) ? topic : GuideTopic.START;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(432, width - 12);
        panelHeight = Math.min(286, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int navigationWidth = Math.min(121, panelWidth / 3);
        navigation.layout(left + 14, top + 42, navigationWidth - 12, panelHeight - 56);
        reading.layout(left + navigationWidth + 21, navigation.y, panelWidth - navigationWidth - 35, navigation.height);
        navigation.fit(topics.size() * ROW_HEIGHT);
        navigationLabels = topics.stream().map(topic -> font.split(topic.title(), navigation.textWidth() - 2 * LABEL_PADDING)).toList();
        wrapPage();
        revealSelection();
        var close = new ClockworkButton(left + panelWidth - 29, top + 11, 16, 16, Component.literal("x"), button -> onClose(), -2);
        close.setTooltip(Tooltip.create(Component.translatable("gui.back")));
        addRenderableWidget(close);
    }

    private void select(int index) {
        GuideTopic topic = topics.get(Mth.clamp(index, 0, topics.size() - 1));
        if (selected != topic) {
            selected = topic;
            reading.offset = 0;
            wrapPage();
        }
        revealSelection();
    }

    private void revealSelection() {
        int row = topics.indexOf(selected) * ROW_HEIGHT;
        if (row < navigation.offset) {
            navigation.moveTo(row);
        } else if (row + ROW_HEIGHT > navigation.offset + navigation.height) {
            navigation.moveTo(row + ROW_HEIGHT - navigation.height);
        }
    }

    private void wrapPage() {
        lines.clear();
        int y = wrap(selected.title(), 0, true);
        y += 7;
        for (int i = 1; i <= selected.coreParagraphs; i++) {
            y = wrapParagraph(false, i, y);
        }
        if (colonies) {
            for (int i = 1; i <= selected.coloniesParagraphs; i++) {
                y = wrapParagraph(true, i, y);
            }
        }
        reading.fit(y - 7);
    }

    private int wrapParagraph(boolean colonies, int index, int y) {
        var heading = selected.heading(colonies, index);
        if (heading != null) {
            y = wrap(heading, y, true) + 2;
        }
        return wrap(selected.paragraph(colonies, index), y, false) + 7;
    }

    private int wrap(Component text, int y, boolean heading) {
        if (heading) {
            text = text.copy().withStyle(ChatFormatting.BOLD);
        }
        for (var line : font.split(text, reading.textWidth() - 8)) {
            lines.add(new Line(line, y, heading ? ClockworkUi.GREEN : ClockworkUi.TEXT));
            y += LINE_HEIGHT;
        }
        return y;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        extractTransparentBackground(graphics);
        ClockworkUi.slice(graphics, "9slice_main_32", left, top, panelWidth, panelHeight);
        ClockworkUi.header(graphics, font, title, "icon_golem_16", left + 8, top + 8, panelWidth - 16, 19);
        ClockworkUi.slice(graphics, "9slice_inset_24", navigation.x - 6, navigation.y - 6,
                navigation.width + 12, navigation.height + 12);
        ClockworkUi.slice(graphics, "9slice_dark_24", reading.x - 6, reading.y - 6, reading.width + 12, reading.height + 12);

        graphics.enableScissor(navigation.x, navigation.y, navigation.x + navigation.textWidth(), navigation.y + navigation.height);
        for (int i = 0; i < topics.size(); i++) {
            var topic = topics.get(i);
            int y = navigation.y + i * ROW_HEIGHT - navigation.offset;
            if (y + ROW_HEIGHT <= navigation.y || y >= navigation.y + navigation.height) {
                continue;
            }
            boolean hovered = navigation.contains(mouseX, mouseY) && mouseX < navigation.x + navigation.textWidth()
                    && mouseY >= y && mouseY < y + ROW_HEIGHT;
            if (topic == selected || hovered) {
                ClockworkUi.button(graphics, topic == selected ? "button_selected_72x20" : "button_hover_72x20",
                        navigation.x, y, navigation.textWidth(), ROW_HEIGHT - 1);
            }
            var label = navigationLabels.get(i);
            int lineCount = Math.min(2, label.size());
            int labelY = y + (ROW_HEIGHT - 1 - lineCount * 9) / 2;
            int color = topic == selected || hovered ? ClockworkUi.TEXT : ClockworkUi.INK;
            for (int line = 0; line < lineCount; line++) {
                graphics.text(font, label.get(line), navigation.x + LABEL_PADDING, labelY + line * 9, color, topic == selected || hovered);
            }
        }
        graphics.disableScissor();

        graphics.enableScissor(reading.x, reading.y, reading.x + reading.textWidth(), reading.y + reading.height);
        for (var line : lines) {
            int y = reading.y + line.y() - reading.offset;
            if (y + LINE_HEIGHT > reading.y && y < reading.y + reading.height) {
                graphics.text(font, line.text(), reading.x + 4, y, line.color(), false);
            }
        }
        graphics.disableScissor();
        drawScrollbar(graphics, navigation, mouseX, mouseY);
        drawScrollbar(graphics, reading, mouseX, mouseY);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawScrollbar(GuiGraphicsExtractor graphics, Scroll scroll, int mouseX, int mouseY) {
        if (scroll.limit() == 0) {
            return;
        }
        int x = scroll.trackX();
        graphics.fill(x, scroll.y, x + TRACK_WIDTH, scroll.y + scroll.height, 0xff423327);
        ClockworkUi.scrollThumb(graphics, x, scroll.thumbY(), TRACK_WIDTH, scroll.thumbHeight(),
                scroll.onTrack(mouseX, mouseY), dragging == scroll);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            double x = event.x();
            double y = event.y();
            for (Scroll scroll : List.of(navigation, reading)) {
                if (scroll.onTrack(x, y)) {
                    dragging = scroll;
                    scroll.startDrag(y);
                    return true;
                }
            }
            if (navigation.contains(x, y)) {
                int index = (int) (y - navigation.y + navigation.offset) / ROW_HEIGHT;
                if (index < topics.size()) {
                    select(index);
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging != null) {
            dragging.drag(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (navigation.contains(x, y)) {
            navigation.moveTo(navigation.offset - (int) Math.round(vertical * ROW_HEIGHT * 2));
            return true;
        }
        if (reading.contains(x, y)) {
            reading.moveTo(reading.offset - (int) Math.round(vertical * LINE_HEIGHT * 3));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case GLFW.GLFW_KEY_UP -> select(topics.indexOf(selected) - 1);
            case GLFW.GLFW_KEY_DOWN -> select(topics.indexOf(selected) + 1);
            case GLFW.GLFW_KEY_PAGE_UP -> reading.moveTo(reading.offset - reading.height + LINE_HEIGHT);
            case GLFW.GLFW_KEY_PAGE_DOWN -> reading.moveTo(reading.offset + reading.height - LINE_HEIGHT);
            default -> {
                return super.keyPressed(event);
            }
        }
        return true;
    }

    @Override
    public void onClose() {
        if (previous instanceof MenuAccess<?> container && (minecraft.player == null
                || (container.getMenu() != minecraft.player.inventoryMenu && container.getMenu() != minecraft.player.containerMenu))) {
            minecraft.setScreen(null);
        } else {
            minecraft.setScreen(previous);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record Line(FormattedCharSequence text, int y, int color) {}

    private static final class Scroll {
        private int x;
        private int y;
        private int width;
        private int height;
        private int content;
        private int offset;
        private double dragInset;

        void layout(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        void fit(int content) {
            this.content = content;
            moveTo(offset);
        }

        int limit() {
            return Math.max(0, content - height);
        }

        void moveTo(int requested) {
            offset = Mth.clamp(requested, 0, limit());
        }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }

        int textWidth() {
            return width - TRACK_WIDTH - 3;
        }

        int trackX() {
            return x + width - TRACK_WIDTH;
        }

        boolean onTrack(double mouseX, double mouseY) {
            return limit() > 0 && contains(mouseX, mouseY) && mouseX >= trackX();
        }

        int thumbHeight() {
            return Math.max(12, height * height / content);
        }

        int thumbY() {
            return y + (height - thumbHeight()) * offset / limit();
        }

        void startDrag(double mouseY) {
            double relative = mouseY - thumbY();
            dragInset = relative >= 0 && relative < thumbHeight() ? relative : thumbHeight() / 2.0;
            drag(mouseY);
        }

        void drag(double mouseY) {
            int travel = height - thumbHeight();
            if (travel > 0) {
                moveTo((int) Math.round((mouseY - y - dragInset) * limit() / travel));
            }
        }
    }
}
