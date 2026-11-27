package net.sprocketgames.clockwork.core.compat;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.client.gui.GuideAccess;

@JeiPlugin
public final class GuideJei implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "guide");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        GuideAccess.setItemOverlay(() -> hoveredItem(runtime), runtime.getIngredientListOverlay()::hasKeyboardFocus);
    }

    @Override
    public void onRuntimeUnavailable() {
        GuideAccess.setItemOverlay(null, null);
    }

    private static ItemStack hoveredItem(IJeiRuntime runtime) {
        var grid = runtime.getIngredientListOverlay().getIngredientUnderMouse();
        if (grid.isPresent()) {
            return grid.flatMap(ITypedIngredient::getItemStack).orElse(ItemStack.EMPTY);
        }
        var bookmark = runtime.getBookmarkOverlay().getItemStackUnderMouse();
        if (bookmark != null && !bookmark.isEmpty()) {
            return bookmark;
        }
        var recipes = runtime.getRecipesGui();
        return Minecraft.getInstance().screen == recipes
                ? recipes.getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
    }
}
