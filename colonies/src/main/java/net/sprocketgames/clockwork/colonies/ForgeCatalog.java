package net.sprocketgames.clockwork.colonies;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.resource.ListenerKey;
import org.jspecify.annotations.Nullable;

public final class ForgeCatalog {
    public static final int FUEL_SLOT = 0;
    public static final int FIRST_INPUT = 1;
    public static final int INPUT_SLOTS = 3;
    public static final int BLAZE_SLOT = FIRST_INPUT + INPUT_SLOTS;
    public static final TagKey<Item> FUEL = TagKey.create(Registries.ITEM, ClockworkColonies.id("forge_fuel"));
    private static final ListenerKey<Loader> KEY = ListenerKey.create(ClockworkColonies.id("forge_processing"));
    private static final FileToIdConverter FILES = FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + "forge/processing");

    private ForgeCatalog() {}

    static void addReloadListener(AddServerReloadListenersEvent event) {
        event.addRetainedListener(KEY, new Loader());
    }

    public static Optional<Process> resolve(ServerLevel level, ItemStack stack) {
        if (stack.isEmpty() || !stack.isItemEnabled(level.enabledFeatures())) {
            return Optional.empty();
        }
        var server = level.getServer();
        var rules = server.getServerResources().managers().getListener(KEY).rules;
        var rule = rules.get(stack.getItem());
        if (rule == null) {
            return Optional.empty();
        }
        var recipe = server.getRecipeManager().byKey(rule.recipe()).map(holder -> holder.value()).orElse(null);
        var input = new SingleRecipeInput(stack.copyWithCount(1));
        if (!(recipe instanceof AbstractCookingRecipe cooking)
                || (cooking.getType() != RecipeType.SMELTING && cooking.getType() != RecipeType.BLASTING)
                || cooking.cookingTime() <= 0 || !cooking.matches(input, level)) {
            return Optional.empty();
        }
        var output = cooking.assemble(input);
        if (output.isEmpty() || !output.isItemEnabled(level.enabledFeatures()) || output.getCount() > output.getMaxStackSize()) {
            return Optional.empty();
        }
        boolean oreInput = stack.is(Tags.Items.RAW_MATERIALS) || stack.is(Tags.Items.ORES);
        return Optional.of(new Process(rule.recipe(), output, cooking.cookingTime(), oreInput));
    }

    static List<Item> outputs(ServerLevel level) {
        return recipeView(level).outputs();
    }

    static List<Optional<Item>> focusInputs(ServerLevel level, List<Item> focuses) {
        if (focuses.isEmpty()) return List.of();
        var inputs = inputsByOutput(level);
        return focuses.stream().map(output -> Optional.ofNullable(inputs.get(output)).map(List::getFirst)).toList();
    }

    static Map<Item, List<Item>> inputsByOutput(ServerLevel level) {
        return recipeView(level).inputsByOutput();
    }

    private static RecipeView recipeView(ServerLevel level) {
        var catalog = level.getServer().getServerResources().managers().getListener(KEY);
        if (catalog.recipeView == null) {
            var inputs = new HashMap<Item, List<Item>>();
            var byId = Comparator.comparing(BuiltInRegistries.ITEM::getKey);
            catalog.rules.keySet().stream().sorted(byId).forEach(item ->
                    resolve(level, item.getDefaultInstance()).ifPresent(process ->
                            inputs.computeIfAbsent(process.output().getItem(), unused -> new java.util.ArrayList<>()).add(item)));
            inputs.replaceAll((item, matches) -> List.copyOf(matches));
            catalog.recipeView = new RecipeView(inputs.keySet().stream().sorted(byId).toList(), Map.copyOf(inputs));
        }
        return catalog.recipeView;
    }

    private record RecipeView(List<Item> outputs, Map<Item, List<Item>> inputsByOutput) {}

    public static int fuelTicks(ServerLevel level, ItemStack fuel) {
        return !fuel.is(FUEL) || !fuel.isItemEnabled(level.enabledFeatures()) || fuel.getCraftingRemainder() != null
                ? 0 : Math.max(0, fuel.getBurnTime(RecipeType.SMELTING, level.fuelValues()));
    }

    public record Process(ResourceKey<Recipe<?>> recipe, ItemStack output, int cookingTicks,
                          boolean scalesWithLevel) {}

    private record Rule(Item input, ResourceKey<Recipe<?>> recipe) {
        private static final Codec<Rule> CODEC = RecordCodecBuilder.<Rule>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("input").forGetter(Rule::input),
                ResourceKey.codec(Registries.RECIPE).fieldOf("recipe").forGetter(Rule::recipe)
        ).apply(instance, Rule::new)).validate(rule -> rule.input == Items.AIR
                ? DataResult.error(() -> "Forge input must not be air") : DataResult.success(rule));
    }

    private static final class Loader extends SimplePreparableReloadListener<Map<Item, Rule>> {
        private Map<Item, Rule> rules = Map.of();
        private @Nullable RecipeView recipeView;

        @Override
        protected Map<Item, Rule> prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<Identifier, Rule> definitions = new HashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, FILES, makeConditionalOps(), Rule.CODEC, definitions);
            Map<Item, Rule> byInput = new HashMap<>();
            var conflicts = new HashSet<Item>();
            for (var rule : definitions.values()) {
                if (byInput.putIfAbsent(rule.input(), rule) != null) {
                    conflicts.add(rule.input());
                }
            }
            for (var input : conflicts) {
                byInput.remove(input);
                LogUtils.getLogger().error("Skipping Forge input {} because several definitions specify it.",
                        BuiltInRegistries.ITEM.getKey(input));
            }
            return Map.copyOf(byInput);
        }

        @Override
        protected void apply(Map<Item, Rule> rules, ResourceManager manager, ProfilerFiller profiler) {
            this.rules = rules;
            recipeView = null;
        }
    }
}
