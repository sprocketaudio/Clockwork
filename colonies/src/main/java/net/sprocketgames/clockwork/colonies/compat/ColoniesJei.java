package net.sprocketgames.clockwork.colonies.compat;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.MineCatalog;

@JeiPlugin
public final class ColoniesJei implements IModPlugin {
    private static final Set<MineCatalog.Source> registeredMining = new HashSet<>();
    private static List<MineCatalog.Source> visibleMining = List.of();
    private static final Set<MineCatalog.Source> registeredQuarry = new HashSet<>();
    private static List<MineCatalog.Source> visibleQuarry = List.of();
    private static final Set<GrowingRecipeCategory.Route> registeredGrowing = new HashSet<>();
    private static List<GrowingRecipeCategory.Route> visibleGrowing = List.of();
    private static IJeiRuntime runtime;

    @Override
    public Identifier getPluginUid() {
        return ClockworkColonies.id("starter_mine");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new MineRecipeCategory(gui, MineRecipeCategory.MINING),
                new MineRecipeCategory(gui, MineRecipeCategory.QUARRY), new GrowingRecipeCategory(gui));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(ColoniesContent.MINE_ITEM.get(), MineRecipeCategory.MINING);
        registration.addRecipeCatalyst(ColoniesContent.QUARRY_ITEM.get(), MineRecipeCategory.QUARRY);
        registration.addRecipeCatalyst(ColoniesContent.FARM_ITEM.get(), GrowingRecipeCategory.TYPE);
        registration.addRecipeCatalyst(ColoniesContent.LUMBERYARD_ITEM.get(), GrowingRecipeCategory.TYPE);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        visibleMining = MineCatalog.ClientSources.sources();
        registeredMining.clear();
        registeredMining.addAll(visibleMining);
        registration.addRecipes(MineRecipeCategory.MINING, visibleMining);
        visibleQuarry = quarryRoutes();
        registeredQuarry.clear();
        registeredQuarry.addAll(visibleQuarry);
        registration.addRecipes(MineRecipeCategory.QUARRY, visibleQuarry);
        visibleGrowing = growingRoutes();
        registeredGrowing.clear();
        registeredGrowing.addAll(visibleGrowing);
        registration.addRecipes(GrowingRecipeCategory.TYPE, visibleGrowing);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        updateRecipes();
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }

    public static void updateRecipes() {
        visibleMining = update(MineRecipeCategory.MINING, visibleMining, MineCatalog.ClientSources.sources(), registeredMining);
        visibleQuarry = update(MineRecipeCategory.QUARRY, visibleQuarry, quarryRoutes(), registeredQuarry);
        visibleGrowing = update(GrowingRecipeCategory.TYPE, visibleGrowing, growingRoutes(), registeredGrowing);
    }

    private static List<MineCatalog.Source> quarryRoutes() {
        return MineCatalog.ClientSources.quarryOutputs().stream()
                .map(item -> new MineCatalog.Source(item, Optional.empty())).toList();
    }

    private static List<GrowingRecipeCategory.Route> growingRoutes() {
        return MineCatalog.ClientSources.plantings().stream().flatMap(planting -> planting.outputs().stream()
                .map(output -> new GrowingRecipeCategory.Route(planting.appearance().workplace(), planting.input(), output.item()))).toList();
    }

    private static <T> List<T> update(IRecipeType<T> type, List<T> visible, List<T> current, Set<T> registered) {
        if (runtime == null || visible.equals(current)) return visible;
        var recipes = runtime.getRecipeManager();
        var old = new HashSet<>(visible);
        var next = new HashSet<>(current);
        var added = current.stream().filter(registered::add).toList();
        recipes.hideRecipes(type, visible.stream().filter(recipe -> !next.contains(recipe)).toList());
        recipes.addRecipes(type, added);
        var newlyAdded = new HashSet<>(added);
        recipes.unhideRecipes(type, current.stream()
                .filter(recipe -> !old.contains(recipe) && !newlyAdded.contains(recipe)).toList());
        return current;
    }
}
