package net.sprocketgames.clockwork.colonies.compat;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.FacilityKind;

final class GrowingRecipeCategory implements IRecipeCategory<GrowingRecipeCategory.Route> {
    static final IRecipeType<Route> TYPE = IRecipeType.create(ClockworkColonies.id("growing"), Route.class);
    private final IDrawable icon;

    GrowingRecipeCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemLike(ColoniesContent.FARM_ITEM.get());
    }

    @Override
    public IRecipeType<Route> getRecipeType() { return TYPE; }

    @Override
    public Component getTitle() { return Component.translatable("clockwork_colonies.jei.growing"); }

    @Override
    public int getWidth() { return 150; }

    @Override
    public int getHeight() { return 28; }

    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Route route, IFocusGroup focus) {
        builder.addInputSlot(4, 6).setStandardSlotBackground().addItemStack(new ItemStack(route.input()));
        builder.addOutputSlot(129, 6).setStandardSlotBackground().addItemStack(new ItemStack(route.output()));
    }

    @Override
    public void draw(Route route, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        graphics.textWithWordWrap(Minecraft.getInstance().font, route.kind().displayName(), 27, 10, 95, 0xff503324, false);
    }

    record Route(FacilityKind kind, Item input, Item output) {
    }
}
