package net.sprocketgames.clockwork.core.golem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class GolemProgressionSettings {
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<List<Integer>> THRESHOLDS;
    private static final Map<MechanicalTrait, ModConfigSpec.IntValue> TRAITS = new EnumMap<>(MechanicalTrait.class);

    static {
        var builder = new ModConfigSpec.Builder();
        THRESHOLDS = builder.comment("Increasing cumulative XP thresholds for levels 2 through 5.")
                .define("thresholds", List.of(100, 300, 750, 1500), GolemProgressionSettings::validThresholds);
        builder.push("mechanicalTraits");
        for (var trait : MechanicalTrait.ALL) {
            TRAITS.put(trait, builder.defineInRange(trait.getSerializedName(), trait.defaultValue, 1, trait.maximum));
        }
        builder.pop();
        SPEC = builder.build();
    }

    private GolemProgressionSettings() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "clockwork-golem-skills-server.toml");
    }

    static List<Integer> thresholds() {
        return SPEC.isLoaded() ? THRESHOLDS.get() : THRESHOLDS.getDefault();
    }

    static int traitValue(MechanicalTrait trait) {
        var setting = TRAITS.get(trait);
        return SPEC.isLoaded() ? setting.get() : setting.getDefault();
    }

    private static boolean validThresholds(Object value) {
        if (!(value instanceof List<?> values) || values.size() != ProfessionSkill.MAX_LEVEL - 1) {
            return false;
        }
        int previous = 0;
        for (Object entry : values) {
            if (!(entry instanceof Integer threshold) || threshold <= previous) {
                return false;
            }
            previous = threshold;
        }
        return true;
    }
}
