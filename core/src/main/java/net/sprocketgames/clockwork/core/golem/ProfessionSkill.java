package net.sprocketgames.clockwork.core.golem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public record ProfessionSkill(Identifier id, Component name, int experience, LevelProgress levels,
                              Optional<Component> benefit, List<Component> extraDetails) {
    public static final int MAX_LEVEL = 5;
    private static final Map<Identifier, Definition> DEFINITIONS = new HashMap<>();

    public static final StreamCodec<RegistryFriendlyByteBuf, ProfessionSkill> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, ProfessionSkill::id,
            ComponentSerialization.TRUSTED_STREAM_CODEC, ProfessionSkill::name,
            ByteBufCodecs.VAR_INT, ProfessionSkill::experience,
            LevelProgress.STREAM_CODEC, ProfessionSkill::levels,
            ByteBufCodecs.optional(ComponentSerialization.TRUSTED_STREAM_CODEC), ProfessionSkill::benefit,
            ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(2)), ProfessionSkill::extraDetails,
            ProfessionSkill::new);

    public ProfessionSkill(Identifier id, Component name, int experience) {
        this(id, name, experience, LevelProgress.from(experience), Optional.empty(), List.of());
    }

    public static void register(Identifier id, Component name) {
        register(id, name, level -> null);
    }

    public static synchronized void register(Identifier id, Component name, IntFunction<@Nullable Component> benefit) {
        register(id, name, benefit, null);
    }

    public static synchronized void register(Identifier id, Component name, IntFunction<@Nullable Component> benefit,
                                             @Nullable Mastery mastery) {
        if (DEFINITIONS.putIfAbsent(id, new Definition(name, benefit, mastery)) != null) {
            throw new IllegalArgumentException("Duplicate profession skill: " + id);
        }
    }

    static synchronized List<ProfessionSkill> views(Map<Identifier, Integer> experience, Set<Identifier> mastered,
                                                    @Nullable Identifier current) {
        var ids = new TreeSet<>(DEFINITIONS.keySet());
        ids.addAll(experience.keySet());
        var skills = new ArrayList<ProfessionSkill>();
        if (current != null) {
            ids.remove(current);
            skills.add(view(current, experience.getOrDefault(current, 0), mastered.contains(current)));
        }
        for (var id : ids) {
            skills.add(view(id, experience.getOrDefault(id, 0), mastered.contains(id)));
        }
        return skills;
    }

    private static ProfessionSkill view(Identifier id, int experience, boolean mastered) {
        var definition = DEFINITIONS.get(id);
        if (definition == null) {
            return new ProfessionSkill(id, Component.translatable(id.toLanguageKey("block")), experience);
        }
        var levels = LevelProgress.from(experience);
        var details = new ArrayList<Component>(2);
        if (levels.level() < MAX_LEVEL) {
            var next = definition.benefit().apply(levels.level() + 1);
            if (next != null) {
                details.add(Component.translatable("clockwork_core.golem.skill_next_benefit", next));
            }
        }
        if (definition.mastery() != null) {
            var mastery = definition.mastery();
            details.add(Component.translatable(mastered ? "clockwork_core.golem.master_unlocked" : "clockwork_core.golem.master_reward",
                    mastery.name(), mastery.bonus().description()));
        }
        return new ProfessionSkill(id, definition.name(), experience, levels,
                Optional.ofNullable(definition.benefit().apply(levels.level())), List.copyOf(details));
    }

    public int level() {
        return levels.level();
    }

    public int nextThreshold() {
        return levels.next();
    }

    public double progress() {
        int next = nextThreshold();
        int start = levels.start();
        return next == 0 ? 1 : (experience - start) / (double) (next - start);
    }

    static boolean earnsYieldBonus(int experience) {
        int interval = yieldBonusInterval(level(experience));
        return interval > 0 && ((long) experience + 1) % interval == 0;
    }

    public static Component productionBenefit(int level) {
        int interval = yieldBonusInterval(level);
        return switch (interval) {
            case 0 -> Component.translatable("clockwork_core.golem.skill_base_yield");
            case 1 -> Component.translatable("clockwork_core.golem.skill_full_yield");
            default -> Component.translatable("clockwork_core.golem.skill_bonus_yield", interval);
        };
    }

    private static int yieldBonusInterval(int level) {
        return switch (level) {
            case 2 -> 5;
            case 3 -> 3;
            case 4 -> 2;
            case 5 -> 1;
            default -> 0;
        };
    }

    public static int minimumExperience(int level) {
        if (level < 1 || level > MAX_LEVEL) throw new IllegalArgumentException("Unknown profession level " + level);
        return level == 1 ? 0 : GolemProgressionSettings.thresholds().get(level - 2);
    }

    public static int level(int experience) {
        int level = 1;
        for (int threshold : GolemProgressionSettings.thresholds()) {
            if (experience < threshold) {
                break;
            }
            level++;
        }
        return level;
    }

    public static @Nullable Mastery mastery(Identifier id) {
        var definition = DEFINITIONS.get(id);
        return definition == null ? null : definition.mastery();
    }

    public record Mastery(Component name, GolemBonus.Amount bonus) {}

    public record LevelProgress(int level, int start, int next) {
        private static final StreamCodec<RegistryFriendlyByteBuf, LevelProgress> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, LevelProgress::level, ByteBufCodecs.VAR_INT, LevelProgress::start,
                ByteBufCodecs.VAR_INT, LevelProgress::next, LevelProgress::new);

        static LevelProgress from(int experience) {
            int level = ProfessionSkill.level(experience);
            return new LevelProgress(level, minimumExperience(level), level == MAX_LEVEL ? 0 : minimumExperience(level + 1));
        }
    }

    private record Definition(Component name, IntFunction<@Nullable Component> benefit, @Nullable Mastery mastery) {}
}
