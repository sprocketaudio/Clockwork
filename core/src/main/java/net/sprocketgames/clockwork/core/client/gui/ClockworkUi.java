package net.sprocketgames.clockwork.core.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.sprocketgames.clockwork.core.ClockworkCore;

public final class ClockworkUi {
    public static final int TEXT = 0xffffedce;
    public static final int MUTED = 0xffdcc8aa;
    public static final int GREEN = 0xffc8ebbd;
    public static final int INK = 0xff312216;
    public static final int SECONDARY_INK = 0xff533d2a;
    private static final int SIZE = 512;
    private static final String PATH = "textures/gui/";
    private static final Identifier ATLAS = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, PATH + "atlas_512.png");
    private static final JsonObject REGIONS = metadata("atlas_map.json");
    private static final JsonObject BORDERS = metadata("slice_borders.json");

    private ClockworkUi() {
    }

    public static void sprite(GuiGraphicsExtractor g, String name, int x, int y) {
        var r = region(name);
        blit(g, x, y, r.w, r.h, r.x, r.y, r.w, r.h);
    }

    public static void scrollThumb(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean hovered, boolean dragging) {
        String plate = dragging ? "plate_selected_20" : hovered ? "plate_hover_20" : "plate_normal_20";
        sliced(g, region(plate), x, y, width, height, 3, 3, 3, 3);
        int gripY = y + height / 2 - 1;
        g.fill(x + 3, gripY, x + width - 3, gripY + 1, 0x88492c22);
        g.fill(x + 3, gripY + 2, x + width - 3, gripY + 3, 0x88492c22);
    }

    public static void playerInventoryFrame(GuiGraphicsExtractor g, int firstSlotX, int firstSlotY) {
        slice(g, "9slice_dark_24", firstSlotX - 5, firstSlotY - 5, 170, 84);
    }

    public static void slots(GuiGraphicsExtractor g, List<Slot> slots, int x, int y) {
        for (Slot slot : slots) {
            sprite(g, "item_slot_normal_18", x + slot.x - 1, y + slot.y - 1);
        }
    }

    public static void slice(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
        var r = region(name);
        var b = BORDERS.getAsJsonArray(name);
        int l = b.get(0).getAsInt(), t = b.get(1).getAsInt(), right = b.get(2).getAsInt(), bottom = b.get(3).getAsInt();
        sliced(g, r, x, y, w, h, l, t, right, bottom);
    }

    public static void button(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
        sliced(g, region(name), x, y, w, h, 6, 5, 6, 5);
    }

    private static void sliced(GuiGraphicsExtractor g, Region r, int x, int y, int w, int h, int l, int t, int right, int bottom) {
        int[] srcX = {r.x, r.x + l, r.x + r.w - right, r.x + r.w};
        int[] srcY = {r.y, r.y + t, r.y + r.h - bottom, r.y + r.h};
        int[] dstX = {x, x + l, x + w - right, x + w};
        int[] dstY = {y, y + t, y + h - bottom, y + h};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                blit(g, dstX[col], dstY[row], dstX[col+1] - dstX[col], dstY[row+1] - dstY[row],
                        srcX[col], srcY[row], srcX[col+1] - srcX[col], srcY[row+1] - srcY[row]);
            }
        }
    }

    public static void header(GuiGraphicsExtractor g, Font font, Component title, String icon, int x, int y, int w) {
        header(g, font, title, icon, x, y, w, 0);
    }

    public static void header(GuiGraphicsExtractor g, Font font, Component title, String icon, int x, int y, int w, int titleInset) {
        header(g, font, title, icon, x, y, w, titleInset, 0);
    }

    public static void header(GuiGraphicsExtractor g, Font font, Component title, String icon, int x, int y, int w,
                              int titleInset, int titleYOffset) {
        slice(g, "9slice_header_32x18", x, y, w, 24);
        sprite(g, icon, x + 8, y + 3);
        label(g, font, title, x + 30, y + 7 + titleYOffset, w - 40 - titleInset, TEXT);
    }

    public static void meter(GuiGraphicsExtractor g, int x, int y, double fraction, boolean patina) {
        meter(g, x, y, 100, fraction, patina);
    }

    static void meter(GuiGraphicsExtractor g, int x, int y, int width, double fraction, boolean patina) {
        meter(g, x, y, width, fraction, patina ? "progress_fill_patina_94x6" : "progress_fill_copper_94x6");
    }

    public static void experienceMeter(GuiGraphicsExtractor g, int x, int y, double fraction) {
        experienceMeter(g, x, y, 100, fraction);
    }

    static void experienceMeter(GuiGraphicsExtractor g, int x, int y, int width, double fraction) {
        meter(g, x, y, width, fraction, fraction >= 1 ? "progress_fill_full_94x6" : "progress_fill_patina_94x6");
    }

    public static void maintenanceMeter(GuiGraphicsExtractor g, int x, int y, int width, int percent) {
        String fill = percent > 80 ? "progress_fill_full_94x6"
                : percent > 20 ? "progress_fill_patina_94x6" : "progress_fill_copper_94x6";
        meter(g, x, y, width, percent / 100.0, fill);
    }

    private static void meter(GuiGraphicsExtractor g, int x, int y, int width, double fraction, String fillSprite) {
        var frame = region("progress_empty_100x10");
        int cap = 3;
        int trackWidth = width - 2 * cap;
        int sourceTrackWidth = frame.w - 2 * cap;
        if (width == frame.w) {
            blit(g, x, y, frame.w, frame.h, frame.x, frame.y, frame.w, frame.h);
        } else {
            blit(g, x, y, cap, frame.h, frame.x, frame.y, cap, frame.h);
            blit(g, x + cap, y, trackWidth, frame.h, frame.x + cap, frame.y, sourceTrackWidth, frame.h);
            blit(g, x + width - cap, y, cap, frame.h, frame.x + frame.w - cap, frame.y, cap, frame.h);
        }

        double progress = Math.clamp(fraction, 0, 1);
        int fill = (int) Math.round(trackWidth * progress);
        if (fill > 0) {
            var r = region(fillSprite);
            int sourceFill = Math.max(1, (int) Math.round(r.w * progress));
            blit(g, x + cap, y + 2, fill, r.h, r.x, r.y, sourceFill, r.h);
        }
    }

    public static void label(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int maxWidth, int color) {
        label(g, font, text, x, y, maxWidth, color, true);
    }

    public static void label(GuiGraphicsExtractor g, Font font, Component text, int x, int y,
                             int maxWidth, int color, boolean shadow) {
        g.text(font, font.width(text) <= maxWidth ? text.getVisualOrderText()
                : Language.getInstance().getVisualOrder(font.substrByWidth(text, maxWidth - font.width("…"))), x, y, color, shadow);
        if (font.width(text) > maxWidth) {
            g.text(font, "…", x + maxWidth - font.width("…"), y, color, shadow);
        }
    }

    private static void blit(GuiGraphicsExtractor g, int x, int y, int w, int h, int u, int v, int sw, int sh) {
        if (w > 0 && h > 0) {
            g.blit(ATLAS, x, y, x + w, y + h, u / (float) SIZE, (u + sw) / (float) SIZE,
                    v / (float) SIZE, (v + sh) / (float) SIZE);
        }
    }

    private static Region region(String name) {
        var r = REGIONS.getAsJsonObject(name);
        return new Region(r.get("x").getAsInt(), r.get("y").getAsInt(), r.get("w").getAsInt(), r.get("h").getAsInt());
    }

    private static JsonObject metadata(String file) {
        var stream = ClockworkUi.class.getResourceAsStream("/assets/" + ClockworkCore.MOD_ID + "/" + PATH + file);
        if (stream == null) {
            throw new IllegalStateException("Missing UI metadata " + file);
        }
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    private record Region(int x, int y, int w, int h) {
    }
}
