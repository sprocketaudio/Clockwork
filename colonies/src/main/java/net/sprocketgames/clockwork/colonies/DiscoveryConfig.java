package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;

public record DiscoveryConfig(String variant, boolean active, InclusiveRange<Integer> buildings, InclusiveRange<Integer> residents,
                              float hallChance, int maxHallLevel, List<FacilityKind> pool, Optional<Float> veteranChance,
                              Optional<Integer> maxXp, List<MechanicalTrait> traits, int clearance, DiscoveryRewards rewards) implements FeatureConfiguration {
    public static final Codec<DiscoveryConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("variant").forGetter(DiscoveryConfig::variant),
            Codec.BOOL.fieldOf("active").forGetter(DiscoveryConfig::active),
            InclusiveRange.codec(Codec.INT, 1, 12).fieldOf("buildings").forGetter(DiscoveryConfig::buildings),
            InclusiveRange.codec(Codec.INT, 0, 8).fieldOf("residents").forGetter(DiscoveryConfig::residents),
            Codec.floatRange(0, 1).fieldOf("hall_chance").forGetter(DiscoveryConfig::hallChance),
            Codec.intRange(1, 3).fieldOf("max_hall_level").forGetter(DiscoveryConfig::maxHallLevel),
            StringRepresentable.fromEnum(FacilityKind::values).listOf(1, 64).fieldOf("pool").forGetter(DiscoveryConfig::pool),
            Codec.floatRange(0, 1).optionalFieldOf("experienced_chance").forGetter(DiscoveryConfig::veteranChance),
            Codec.intRange(0, 1000).optionalFieldOf("max_experience").forGetter(DiscoveryConfig::maxXp),
            StringRepresentable.fromEnum(MechanicalTrait::values).listOf(1, 64).optionalFieldOf("traits",
                    List.of(MechanicalTrait.values())).forGetter(DiscoveryConfig::traits),
            Codec.intRange(1, 3).optionalFieldOf("building_gap", 1).forGetter(DiscoveryConfig::clearance),
            DiscoveryRewards.CODEC.optionalFieldOf("rewards", DiscoveryRewards.DEFAULT).forGetter(DiscoveryConfig::rewards)
    ).apply(i, DiscoveryConfig::new));
}
