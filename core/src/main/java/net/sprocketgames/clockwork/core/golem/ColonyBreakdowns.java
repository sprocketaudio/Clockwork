package net.sprocketgames.clockwork.core.golem;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.sprocketgames.clockwork.core.ClockworkCore;

final class ColonyBreakdowns extends SavedData {
    private static final int DAY_TICKS = 24_000;
    private static final int TARGET = 3;
    private static final Codec<ColonyBreakdowns> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Breakdown.CODEC.listOf())
            .xmap(ColonyBreakdowns::new, history -> history.byColony);
    private static final SavedDataType<ColonyBreakdowns> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "colony_breakdowns"),
            () -> new ColonyBreakdowns(Map.of()), CODEC);
    private final Map<UUID, List<Breakdown>> byColony;

    private ColonyBreakdowns(Map<UUID, List<Breakdown>> saved) {
        byColony = new HashMap<>(saved);
    }

    static boolean record(ServerLevel level, UUID colony, UUID worker) {
        var data = level.getServer().getDataStorage().computeIfAbsent(TYPE);
        long now = level.getGameTime();
        var recent = new ArrayList<>(data.byColony.getOrDefault(colony, List.of()));
        recent.removeIf(event -> event.worker.equals(worker) || now - event.tick >= DAY_TICKS || event.tick > now);
        recent.add(new Breakdown(worker, now));
        if (recent.size() > TARGET) {
            recent.removeFirst();
        }
        data.byColony.put(colony, List.copyOf(recent));
        data.setDirty();
        return recent.size() == TARGET;
    }

    private record Breakdown(UUID worker, long tick) {
        private static final Codec<Breakdown> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("worker").forGetter(Breakdown::worker),
                Codec.LONG.fieldOf("tick").forGetter(Breakdown::tick)
        ).apply(instance, Breakdown::new));
    }
}
