package net.sprocketgames.clockwork.core.golem;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import org.jspecify.annotations.Nullable;

final class GolemHistory {
    static final int DELIVERY_TARGET = 1_000;
    static final int WORK_TARGET = 10_000;
    static final int REPAIR_TARGET = 100;
    static final int WORKPLACE_TARGET = 20;
    static final MapCodec<GolemHistory> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(0, DELIVERY_TARGET).optionalFieldOf("deliveries", 0).forGetter(history -> history.deliveries),
            Codec.intRange(0, WORK_TARGET).optionalFieldOf("completed_work", 0).forGetter(history -> history.completedWork),
            Codec.intRange(0, REPAIR_TARGET).optionalFieldOf("repairs", 0).forGetter(history -> history.repairs),
            Codec.intRange(0, WORKPLACE_TARGET).optionalFieldOf("workplace_changes", 0).forGetter(history -> history.workplaceChanges),
            UUIDUtil.CODEC.optionalFieldOf("last_workplace").forGetter(history -> Optional.ofNullable(history.lastWorkplace)),
            Codec.BOOL.optionalFieldOf("fully_oxidized", false).forGetter(history -> history.fullyOxidized),
            GolemRoster.Sighting.CODEC.optionalFieldOf("last_seen").forGetter(history -> Optional.ofNullable(history.lastSeen))
    ).apply(instance, (deliveries, completedWork, repairs, workplaceChanges, workplace, oxidized, lastSeen) ->
            new GolemHistory(deliveries, completedWork, repairs, workplaceChanges, workplace.orElse(null), oxidized, lastSeen.orElse(null))));

    int deliveries;
    int completedWork;
    int repairs;
    int workplaceChanges;
    @Nullable UUID lastWorkplace;
    boolean fullyOxidized;
    GolemRoster.@Nullable Sighting lastSeen;

    GolemHistory() {}

    private GolemHistory(int deliveries, int completedWork, int repairs, int workplaceChanges, @Nullable UUID lastWorkplace,
                         boolean fullyOxidized, GolemRoster.@Nullable Sighting lastSeen) {
        this.deliveries = deliveries;
        this.completedWork = completedWork;
        this.repairs = repairs;
        this.workplaceChanges = workplaceChanges;
        this.lastWorkplace = lastWorkplace;
        this.fullyOxidized = fullyOxidized;
        this.lastSeen = lastSeen;
    }
}
