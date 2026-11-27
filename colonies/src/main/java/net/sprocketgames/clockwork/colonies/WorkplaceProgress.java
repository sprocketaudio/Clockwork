package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

final class WorkplaceProgress {
    static final int MAX_LEVEL = 3;

    private int level;
    private WorkplaceExperience experience;
    private boolean levelBasedXp;
    private List<Item> focuses;
    private int cursor;
    private final Runnable changed;

    WorkplaceProgress(State saved, Optional<Identifier> legacyFocus, Runnable changed) {
        level = saved.level();
        experience = saved.experience();
        levelBasedXp = saved.levelBasedXp();
        var ids = saved.focuses().isEmpty() ? saved.legacyFocus().or(() -> legacyFocus).stream().toList() : saved.focuses();
        focuses = ids.stream().flatMap(id -> BuiltInRegistries.ITEM.getOptional(id).stream()).distinct().limit(level).toList();
        cursor = saved.cursor();
        this.changed = changed;
    }

    int level() { return level; }
    long experience() { return experience.points(); }
    List<Item> focuses() { return focuses; }

    void setFocuses(List<Item> items) {
        if (!focuses.equals(items)) {
            focuses = List.copyOf(items);
            cursor = 0;
            changed.run();
        }
    }

    void retainFocuses(List<Item> available) {
        if (!focuses.isEmpty()) {
            setFocuses(focuses.stream().filter(available::contains).toList());
        }
    }

    @Nullable Item nextFocus() {
        return focuses.isEmpty() ? null : focuses.get(Math.floorMod(cursor, focuses.size()));
    }

    void recordProduction(WorkplaceUpgrades.Thresholds thresholds, @Nullable Item output) {
        normalizeExperience(thresholds);
        experience = experience.recordProduction(thresholds.next(level));
        if (output != null && output == nextFocus()) {
            cursor = (Math.floorMod(cursor, focuses.size()) + 1) % focuses.size();
        }
    }

    void normalizeExperience(WorkplaceUpgrades.Thresholds thresholds) {
        long points = experience();
        if (!levelBasedXp && level == 2) {
            points = Math.max(0, points - 20L);
        }
        points = Math.min(points, thresholds.next(level));
        if (!levelBasedXp || points != experience()) {
            experience = new WorkplaceExperience(points);
            levelBasedXp = true;
            changed.run();
        }
    }

    void changeLevel(int target) {
        level = target;
        experience = WorkplaceExperience.INITIAL;
        levelBasedXp = true;
        if (focuses.size() > target) {
            focuses = List.copyOf(focuses.subList(0, target));
            cursor = 0;
        }
        changed.run();
    }

    State snapshot() {
        return new State(level, Optional.empty(), experience, levelBasedXp,
                focuses.stream().map(BuiltInRegistries.ITEM::getKey).toList(), cursor);
    }

    record State(int level, Optional<Identifier> legacyFocus, WorkplaceExperience experience, boolean levelBasedXp,
                 List<Identifier> focuses, int cursor) {
        static final State INITIAL = new State(1, Optional.empty(), WorkplaceExperience.INITIAL, true, List.of(), 0);
        static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(1, MAX_LEVEL).optionalFieldOf("level", 1).forGetter(State::level),
                Identifier.CODEC.optionalFieldOf("focus").forGetter(State::legacyFocus),
                WorkplaceExperience.CODEC.optionalFieldOf("experience", WorkplaceExperience.INITIAL).forGetter(State::experience),
                Codec.BOOL.optionalFieldOf("level_based_xp", false).forGetter(State::levelBasedXp),
                Identifier.CODEC.listOf(0, MAX_LEVEL).optionalFieldOf("focuses", List.of()).forGetter(State::focuses),
                Codec.INT.optionalFieldOf("focus_cursor", 0).forGetter(State::cursor)
        ).apply(instance, State::new));
    }
}
