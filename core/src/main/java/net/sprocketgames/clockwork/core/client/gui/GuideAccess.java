package net.sprocketgames.clockwork.core.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class GuideAccess {
    private static final String OPEN = "clockwork_core.guide.open_guide";
    private static final int HINT_COLOR = 0xffb483;
    private static final KeyMapping KEY = new KeyMapping(OPEN, KeyConflictContext.UNIVERSAL, KeyModifier.CONTROL,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G,
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "clockwork")));
    private static @Nullable Supplier<ItemStack> overlayItem;
    private static @Nullable BooleanSupplier overlayTyping;
    private static ItemStack tooltipItem = ItemStack.EMPTY;
    private static @Nullable Screen tooltipScreen;
    private static int tooltipX;
    private static int tooltipY;

    private GuideAccess() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tooltip(ItemTooltipEvent event) {
        if (GuideTopic.forItem(event.getItemStack()) != null) {
            var hint = KEY.isUnbound() ? Component.translatable("clockwork_core.guide.shortcut.unbound")
                    : Component.translatable("clockwork_core.guide.shortcut", KEY.getTranslatedKeyMessage());
            event.getToolTip().add(hint.withColor(HINT_COLOR));
        }
    }

    @SubscribeEvent
    public static void beforeScreenRender(ScreenEvent.Render.Pre event) {
        tooltipItem = ItemStack.EMPTY;
        tooltipScreen = event.getScreen();
        tooltipX = event.getMouseX();
        tooltipY = event.getMouseY();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rememberTooltip(RenderTooltipEvent.Pre event) {
        if (event.getX() == tooltipX && event.getY() == tooltipY) {
            tooltipItem = event.getItemStack();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void keyPressed(ScreenEvent.KeyPressed.Post event) {
        if (KEY.isActiveAndMatches(InputConstants.getKey(event.getKeyEvent())) && openHovered(event.getScreen())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mousePressed(ScreenEvent.MouseButtonPressed.Post event) {
        if (!event.wasClickHandled() && KEY.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))
                && openHovered(event.getScreen())) {
            event.setResult(ScreenEvent.MouseButtonPressed.Post.Result.FORCE_HANDLED);
        }
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        if (tooltipScreen != minecraft.screen) {
            tooltipScreen = null;
            tooltipItem = ItemStack.EMPTY;
        }
        if (KEY.consumeClick()) {
            while (KEY.consumeClick()) {
                // Collapse repeated presses into one open.
            }

            if (minecraft.player != null && minecraft.screen == null) {
                open(GuideTopic.START);
            }
        }
    }

    public static ClockworkButton button(int x, int y, GuideTopic topic) {
        var button = new ClockworkButton(x, y, 16, 16, Component.literal("?"), pressed -> open(topic));
        button.setTooltip(Tooltip.create(Component.translatable(OPEN)));
        return button;
    }

    public static void setItemOverlay(@Nullable Supplier<ItemStack> hovered, @Nullable BooleanSupplier typing) {
        overlayItem = hovered;
        overlayTyping = typing;
    }

    private static boolean openHovered(Screen screen) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || screen != minecraft.screen || screen instanceof GuideScreen
                || screen.getFocused() instanceof EditBox || (overlayTyping != null && overlayTyping.getAsBoolean())) {
            return false;
        }
        GuideTopic topic = GuideTopic.forItem(hoveredItem(minecraft, screen));
        if (topic == null) {
            return false;
        }
        open(topic);
        return true;
    }

    private static ItemStack hoveredItem(Minecraft minecraft, Screen screen) {
        ItemStack overlay = overlayItem == null ? ItemStack.EMPTY : overlayItem.get();
        if (!overlay.isEmpty()) {
            return overlay;
        }
        var window = minecraft.getWindow();
        double x = minecraft.mouseHandler.getScaledXPos(window);
        double y = minecraft.mouseHandler.getScaledYPos(window);
        if (screen instanceof AbstractContainerScreen<?> container) {
            var slot = container.getHoveredSlot();
            if (slot != null) {
                int left = container.getLeftPos() + slot.x;
                int top = container.getTopPos() + slot.y;
                if (x >= left - 1 && x < left + 17 && y >= top - 1 && y < top + 17) {
                    return slot.getItem();
                }
            }
        }
        return tooltipScreen == screen && (int) x == tooltipX && (int) y == tooltipY ? tooltipItem : ItemStack.EMPTY;
    }

    private static void open(GuideTopic topic) {
        var minecraft = Minecraft.getInstance();
        minecraft.setScreen(new GuideScreen(minecraft.screen, topic));
    }
}
