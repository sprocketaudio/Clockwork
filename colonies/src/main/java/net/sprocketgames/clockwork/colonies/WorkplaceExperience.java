package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

record WorkplaceExperience(long points) {
    static final WorkplaceExperience INITIAL = new WorkplaceExperience(0);
    static final Codec<WorkplaceExperience> CODEC = Codec.LONG
            .validate(points -> points >= 0 ? DataResult.success(points) : DataResult.error(() -> "Workplace XP cannot be negative"))
            .xmap(WorkplaceExperience::new, WorkplaceExperience::points);

    WorkplaceExperience recordProduction(int threshold) {
        return points >= threshold ? this : new WorkplaceExperience(points + 1);
    }
}
