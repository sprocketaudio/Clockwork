package net.sprocketgames.clockwork.core.golem;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.util.RandomSource;

public final class GolemMaintenance {
    static final MapCodec<GolemMaintenance> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(0, 10000).optionalFieldOf("condition", 100).forGetter(state -> state.condition),
            Codec.intRange(0, 10000).optionalFieldOf("lubrication", 100).forGetter(state -> state.lubrication),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("condition_work_ticks", 0).forGetter(state -> state.conditionTicks),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("lubrication_work_ticks", 0).forGetter(state -> state.lubricationTicks)
    ).apply(instance, GolemMaintenance::new));

    private int condition;
    private int lubrication;
    private int conditionTicks;
    private int lubricationTicks;

    private GolemMaintenance(int condition, int lubrication, int conditionTicks, int lubricationTicks) {
        this.condition = condition;
        this.lubrication = lubrication;
        this.conditionTicks = conditionTicks;
        this.lubricationTicks = lubricationTicks;
    }

    static GolemMaintenance full() {
        return new GolemMaintenance(MaintenanceSettings.maxCondition(), MaintenanceSettings.maxLubrication(), 0, 0);
    }

    static GolemMaintenance forDiscovery(UUID id) {
        var random = RandomSource.create(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        int conditionPercent = random.nextIntBetweenInclusive(35, 95);
        int lubricationPercent = random.nextIntBetweenInclusive(20, 95);
        return new GolemMaintenance(MaintenanceSettings.maxCondition() * conditionPercent / 100,
                MaintenanceSettings.maxLubrication() * lubricationPercent / 100, 0, 0);
    }

    public int condition() { return Math.min(condition, MaintenanceSettings.maxCondition()); }
    public int lubrication() { return Math.min(lubrication, MaintenanceSettings.maxLubrication()); }

    boolean advance(int activeTicks, int wearSaving, int greaseSaving) {
        if (condition == 0 || activeTicks <= 0) {
            return false;
        }
        int wearPeriod = period(MaintenanceSettings.wearTicks(), wearSaving);
        long wear = (long) conditionTicks + activeTicks;
        condition = (int) Math.max(0, condition() - wear / wearPeriod);
        conditionTicks = condition == 0 ? 0 : (int) (wear % wearPeriod);
        if (lubrication > 0) {
            int greasePeriod = period(MaintenanceSettings.greaseTicks(), greaseSaving);
            long grease = (long) lubricationTicks + activeTicks;
            lubrication = (int) Math.max(0, lubrication() - grease / greasePeriod);
            lubricationTicks = lubrication == 0 ? 0 : (int) (grease % greasePeriod);
        }
        return true;
    }

    private static int period(int ticks, int saving) {
        return Math.ceilDiv(ticks * 100, 100 - saving);
    }

    boolean set(int condition, int lubrication) {
        boolean changed = this.condition != condition || this.lubrication != lubrication;
        if (this.condition != condition) {
            this.condition = condition;
            conditionTicks = 0;
        }
        if (this.lubrication != lubrication) {
            this.lubrication = lubrication;
            lubricationTicks = 0;
        }
        return changed;
    }
}
