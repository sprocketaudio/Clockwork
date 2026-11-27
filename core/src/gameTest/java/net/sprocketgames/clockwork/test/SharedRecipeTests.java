package net.sprocketgames.clockwork.test;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.neoforged.fml.ModList;
import net.sprocketgames.clockwork.core.CoreContent;

final class SharedRecipeTests {
    private SharedRecipeTests() {}

    static void crafting(GameTestHelper test) {
        check(test, "clockwork_colonies:drive_shaft", 1, 1,
                Items.IRON_INGOT, Items.COPPER_INGOT, Items.IRON_INGOT);
        check(test, "clockwork_colonies:gear_assembly", 3, 1,
                Items.AIR, Items.COPPER_INGOT, Items.AIR, Items.COPPER_INGOT, Items.IRON_NUGGET, Items.COPPER_INGOT, Items.AIR, Items.COPPER_INGOT, Items.AIR);
        check(test, "clockwork_colonies:reinforced_housing", 3, 1,
                Items.COPPER_BLOCK, Items.IRON_INGOT, Items.COPPER_BLOCK, Items.IRON_INGOT, Items.POLISHED_TUFF, Items.IRON_INGOT, Items.COPPER_BLOCK, Items.IRON_INGOT, Items.COPPER_BLOCK);
        check(test, "clockwork_colonies:workplace_upgrade_kit_2", 3, 1,
                Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK, Items.AIR, CoreContent.REINFORCED_HOUSING.get(), Items.AIR, Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK);
        check(test, "clockwork_colonies:workplace_upgrade_kit_3", 3, 1,
                Items.IRON_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.IRON_BLOCK, CoreContent.DRIVE_SHAFT.get(), CoreContent.REINFORCED_HOUSING.get(), CoreContent.DRIVE_SHAFT.get(), Items.IRON_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.IRON_BLOCK);
        check(test, "clockwork_core:cage", 3, 1,
                Items.IRON_BARS, Items.IRON_BARS, Items.IRON_BARS, Items.IRON_BARS, Items.AIR, Items.IRON_BARS, Items.IRON_BARS, Items.IRON_BARS, Items.IRON_BARS);
        check(test, "clockwork_core:shrinking_machine", 3, 1,
                Items.COPPER_BLOCK, Items.COPPER_BLOCK, Items.COPPER_BLOCK, Items.POLISHED_TUFF, Items.PISTON, Items.POLISHED_TUFF, Items.POLISHED_TUFF, CoreContent.GEAR_ASSEMBLY.get(), Items.POLISHED_TUFF);
        check(test, "clockwork_colonies:town_hall", 3, 1,
                Items.BIRCH_LOG, Items.BELL, Items.BIRCH_LOG, Items.COPPER_BLOCK, Items.POLISHED_TUFF, Items.COPPER_BLOCK, Items.POLISHED_TUFF, Items.POLISHED_TUFF, Items.POLISHED_TUFF);
        var hall = CoreContent.TOWN_HALL_ITEM.get();
        boolean coloniesLoaded = ModList.get().isLoaded("clockwork_colonies");
        var displayMod = coloniesLoaded ? "clockwork_colonies" : "clockwork_core";
        test.assertValueEqual(hall.getCreatorModId(test.getLevel().registryAccess(), new ItemStack(hall)), displayMod,
                "Town Hall reports the display mod appropriate to the installed modules");
        var hallId = Identifier.parse("clockwork_colonies:town_hall");
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(hall), hallId, "Town Hall item belongs to the Colonies namespace");
        test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(CoreContent.TOWN_HALL.get()), hallId,
                "Town Hall block belongs to the Colonies namespace");
        var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(CoreContent.CLOCKWORK_TAB);
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(test.getLevel().enabledFeatures(), false,
                test.getLevel().registryAccess()));
        var entries = tab.getDisplayItems().stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())).toList();
        var firstItems = coloniesLoaded
                ? List.of("town_hall", "mine", "warehouse", "farm", "lumberyard", "quarry", "repair_station", "forge",
                        "husbandry", "shrinking_machine")
                : List.of("town_hall", "shrinking_machine");
        test.assertValueEqual(entries.stream().limit(firstItems.size()).map(Identifier::getPath).toList(), firstItems,
                "The Clockwork Creative tab begins with the Town Hall and other buildings");
        test.assertValueEqual(entries.size(), coloniesLoaded ? 23 : 9, "The tab retains all its items");
        test.assertValueEqual(entries.stream().distinct().count(), (long) entries.size(), "Each item appears once");
        test.succeed();
    }

    static void check(GameTestHelper test, String name, int width, int count, Item... grid) {
        var id = Identifier.parse(name);
        var recipe = (CraftingRecipe) test.getLevel().getServer().getRecipeManager()
                .byKey(ResourceKey.create(Registries.RECIPE, id)).orElseThrow().value();
        var input = CraftingInput.of(width, grid.length / width, Arrays.stream(grid).map(ItemStack::new).toList());
        test.assertTrue(recipe.matches(input, test.getLevel()), "Grid matches " + name);
        var result = recipe.assemble(input);
        test.assertTrue(result.is(BuiltInRegistries.ITEM.getValue(id)) && result.getCount() == count, "Crafted " + name);
    }
}
