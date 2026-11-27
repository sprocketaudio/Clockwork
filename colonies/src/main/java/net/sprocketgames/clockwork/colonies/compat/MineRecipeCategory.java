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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.MineCatalog;

final class MineRecipeCategory implements IRecipeCategory<MineCatalog.Source> {
    static final IRecipeType<MineCatalog.Source> MINING = IRecipeType.create(ClockworkColonies.id("mining"), MineCatalog.Source.class);
    static final IRecipeType<MineCatalog.Source> QUARRY = IRecipeType.create(ClockworkColonies.id("quarrying"), MineCatalog.Source.class);
    private final IRecipeType<MineCatalog.Source> type;
    private final IDrawable icon;

    MineRecipeCategory(IGuiHelper gui, IRecipeType<MineCatalog.Source> type) {
        this.type = type;
        icon = gui.createDrawableItemLike(type == QUARRY ? ColoniesContent.QUARRY_ITEM.get() : ColoniesContent.MINE_ITEM.get());
    }

    @Override
    public IRecipeType<MineCatalog.Source> getRecipeType() { return type; }

    @Override
    public Component getTitle() { return Component.translatable(type == QUARRY ? "clockwork_colonies.jei.quarrying" : "clockwork_colonies.jei.mining"); }

    @Override
    public int getWidth() { return 150; }

    @Override
    public int getHeight() { return 46; }

    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public Identifier getIdentifier(MineCatalog.Source recipe) {
        var output = BuiltInRegistries.ITEM.getKey(recipe.output());
        String equipment = recipe.machine().map(BuiltInRegistries.ITEM::getKey).map(id -> id.getNamespace() + "/" + id.getPath())
                .orElse("starter");
        return ClockworkColonies.id((type == QUARRY ? "quarrying/" : "mining/") + output.getNamespace() + "/" + output.getPath() + "/" + equipment);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MineCatalog.Source route, IFocusGroup focus) {
        route.machine().ifPresent(item -> builder.addInputSlot(4, 4).setStandardSlotBackground().addItemStack(new ItemStack(item)));
        builder.addOutputSlot(129, 4).setStandardSlotBackground().addItemStack(new ItemStack(route.output()));
    }

    @Override
    public void draw(MineCatalog.Source route, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        if (type == QUARRY) {
            graphics.textWithWordWrap(font, Component.translatable("clockwork_colonies.jei.quarry_requires"), 4, 5, 117, 0xff503324, false);
            graphics.textWithWordWrap(font, Component.translatable("clockwork_colonies.jei.quarry_boost"), 4, 26, 140, 0xff503324, false);
            return;
        }
        var requirement = route.machine().map(item -> new ItemStack(item).getHoverName())
                .orElseGet(() -> Component.translatable("clockwork_colonies.jei.basic"));
        graphics.textWithWordWrap(font, requirement, route.machine().isPresent() ? 25 : 4, 5,
                route.machine().isPresent() ? 96 : 117, 0xff503324, false);
        graphics.textWithWordWrap(font, Component.translatable("clockwork_colonies.jei.miners_work"), 4, 26, 140, 0xff503324, false);
    }
}
