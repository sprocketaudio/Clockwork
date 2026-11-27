package net.sprocketgames.clockwork.colonies;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;

public record DiscoveryRewards(List<Integer> levelWeights, float secondaryChance) {
    public static final DiscoveryRewards DEFAULT = new DiscoveryRewards(List.of(15, 30, 30, 20, 5), 0.25F);
    private static final Codec<List<Integer>> WEIGHTS = Codec.intRange(0, 1000)
            .listOf(ProfessionSkill.MAX_LEVEL, ProfessionSkill.MAX_LEVEL)
            .validate(weights -> weights.stream().anyMatch(w -> w > 0) ? DataResult.success(weights)
                    : DataResult.error(() -> "At least one discovery level must have positive weight"));
    public static final Codec<DiscoveryRewards> CODEC = RecordCodecBuilder.create(i -> i.group(
            WEIGHTS.optionalFieldOf("level_weights", DEFAULT.levelWeights()).forGetter(DiscoveryRewards::levelWeights),
            Codec.floatRange(0, 1).optionalFieldOf("secondary_chance", DEFAULT.secondaryChance()).forGetter(DiscoveryRewards::secondaryChance)
    ).apply(i, DiscoveryRewards::new));

    public Map<Identifier, Integer> roll(RandomSource random, Optional<Float> legacyChance, Optional<Integer> legacyCap) {
        var skills = ColonyMastery.SKILLS;
        int first = random.nextInt(skills.size());
        var primary = skills.get(first);
        // An explicit legacy datapack setting keeps its original single-profession reward.
        if (legacyChance.isPresent() || legacyCap.isPresent()) {
            int xp = random.nextFloat() < legacyChance.orElse(0.25F) ? random.nextInt(legacyCap.orElse(24) + 1) : 0;
            return xp == 0 ? Map.of() : Map.of(primary, xp);
        }
        int level = primaryLevel(random);
        int primaryXp = experience(random, level, false);
        if (random.nextFloat() >= secondaryChance) return Map.of(primary, primaryXp);
        var secondary = secondary(random, primary, random.nextFloat() < 0.70F);
        int secondLevel = level <= 2 ? level : random.nextIntBetweenInclusive(2, 3);
        return Map.of(primary, primaryXp, secondary, experience(random, secondLevel, true));
    }

    private static final List<List<Identifier>> PAIRS = List.of(
            List.of(FacilityKind.MINE.skillId(), FacilityKind.QUARRY.skillId()),
            List.of(FacilityKind.MINE.skillId(), FacilityKind.FORGE.skillId()),
            List.of(FacilityKind.FARM.skillId(), FacilityKind.HUSBANDRY.skillId()),
            List.of(FacilityKind.LUMBERYARD.skillId(), HaulerWork.SKILL));

    private static Identifier secondary(RandomSource random, Identifier primary, boolean related) {
        var available = ColonyMastery.SKILLS.stream().filter(id -> !id.equals(primary)).toList();
        var candidates = related ? available.stream().filter(id -> PAIRS.stream()
                .anyMatch(pair -> pair.contains(primary) && pair.contains(id))).toList() : available;
        if (candidates.isEmpty()) candidates = available;
        return candidates.get(random.nextInt(candidates.size()));
    }

    private int primaryLevel(RandomSource random) {
        int roll = random.nextInt(levelWeights.stream().mapToInt(Integer::intValue).sum());
        for (int i = 0; i < levelWeights.size(); i++) {
            roll -= levelWeights.get(i);
            if (roll < 0) return i + 1;
        }
        throw new IllegalStateException("Invalid discovery level weights");
    }

    private static int experience(RandomSource random, int level, boolean trained) {
        int minimum = ProfessionSkill.minimumExperience(level);
        if (level == ProfessionSkill.MAX_LEVEL) return minimum;
        int maximum = ProfessionSkill.minimumExperience(level + 1) - 1;
        if (trained && minimum == 0 && maximum > 0) minimum = 1;
        return random.nextIntBetweenInclusive(minimum, maximum);
    }
}
