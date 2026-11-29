package net.sprocketgames.clockwork.core.client.gui;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.sprocketgames.clockwork.core.ClockworkCore;
import org.jspecify.annotations.Nullable;

public enum GuideTopic {
    START("start", 3, 2),
    TIPS("tips", 11, 0),
    TOWN_HALL("town_hall", 3, 4, "town_hall"),
    SHRINKING("shrinking", 2, 0, "shrinking_machine", "miniature_statue"),
    GOLEMS("golems", 3, 1, "copper_tongs"),
    PROFILES("profiles", 1, 2),
    UPGRADES("upgrades", 1, 6, "workplace_upgrade_kit_2", "workplace_upgrade_kit_3", "reinforced_housing", "drive_shaft"),
    MINING("mining", 0, 7, "mine", "rotary_borer", "percussion_drill", "precision_core_drill", "mechanical_piston"),
    FARM("farm", 0, 2, "farm"),
    LUMBERYARD("lumberyard", 0, 3, "lumberyard"),
    QUARRY("quarry", 0, 2, "quarry"),
    FORGE("forge", 0, 2, "forge"),
    ANIMALS("animals", 3, 2, "cage", "miniature_animal", "husbandry", "animal_feed"),
    WAREHOUSE("warehouse", 0, 4, "warehouse"),
    MAINTENANCE("maintenance", 1, 4, "repair_station", "gear_assembly", "lubricant"),
    SETTLEMENTS("settlements", 0, 3);

    private static final String COLONIES = "clockwork_colonies";
    private static final String KEY_ROOT = "clockwork_core.guide.";
    private static final Map<String, GuideTopic> BY_ITEM = Arrays.stream(values())
            .flatMap(topic -> topic.items.stream().map(item -> Map.entry(item, topic)))
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));

    private final String id;
    final int coreParagraphs;
    final int coloniesParagraphs;
    private final List<String> items;

    GuideTopic(String id, int coreParagraphs, int coloniesParagraphs, String... items) {
        this.id = id;
        this.coreParagraphs = coreParagraphs;
        this.coloniesParagraphs = coloniesParagraphs;
        this.items = List.of(items);
    }

    static boolean hasColonies() {
        return ModList.get().isLoaded(COLONIES);
    }

    static List<GuideTopic> available(boolean colonies) {
        return Arrays.stream(values()).filter(topic -> topic.coreParagraphs > 0 || colonies).toList();
    }

    public static @Nullable GuideTopic forItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!item.getNamespace().equals(ClockworkCore.MOD_ID) && !item.getNamespace().equals(COLONIES)) {
            return null;
        }
        return forPath(item.getPath());
    }

    public static GuideTopic forPath(String path) {
        return BY_ITEM.getOrDefault(path, START);
    }

    Component title() {
        return Component.translatable(KEY_ROOT + id + ".title");
    }

    Component paragraph(boolean colonies, int index) {
        return Component.translatable(paragraphKey(colonies, index));
    }

    @Nullable Component heading(boolean colonies, int index) {
        String key = paragraphKey(colonies, index) + ".heading";
        return Language.getInstance().has(key) ? Component.translatable(key) : null;
    }

    private String paragraphKey(boolean colonies, int index) {
        return KEY_ROOT + id + (colonies ? ".colonies." : ".text.") + index;
    }
}
