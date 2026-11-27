package net.sprocketgames.clockwork.core.townhall;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

public final class TownHallAdvancement {
    static final int STABILITY_TICKS = 72_000;
    static final int CHECK_TICKS = 20;
    public static final int STABILITY_SECONDS = STABILITY_TICKS / 20;
    private static @Nullable Rules rules;

    private TownHallAdvancement() {}

    public static void register(Rules extensionRules) {
        rules = extensionRules;
    }

    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (rules == null || server.overworld().getGameTime() % CHECK_TICKS != 0) {
            return;
        }
        for (var settlement : TownHallData.get(server.overworld()).settlements()) {
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, settlement.location().dimension()));
            if (level != null && settlement.level() < TownHallData.MAX_LEVEL) {
                evaluate(level, settlement);
            }
        }
    }

    public static void recheck(ServerLevel level, UUID settlementId) {
        var settlement = TownHallData.get(level).settlement(settlementId);
        if (settlement != null && settlement.location().dimension().equals(level.dimension().identifier())) {
            evaluate(level, settlement);
        }
    }

    static Snapshot evaluate(ServerLevel level, TownHallData.Settlement settlement) {
        if (rules == null || settlement.level() >= TownHallData.MAX_LEVEL) {
            return Snapshot.EMPTY;
        }
        var requirements = rules.check(level, settlement).stream().limit(15).toList();
        var qualification = requirements.isEmpty() || requirements.stream().anyMatch(requirement -> requirement.state() == Qualification.UNMET)
                ? Qualification.UNMET : requirements.stream().allMatch(Requirement::met) ? Qualification.MET : Qualification.UNLOADED;
        var data = TownHallData.get(level);
        int elapsed = data.observeQualification(settlement, level.getGameTime(), qualification);
        var snapshot = new Snapshot(requirements, elapsed, qualification);
        data.setChecklist(settlement.id(), snapshot);
        return snapshot;
    }

    public enum Qualification { MET, UNMET, UNLOADED }

    public record Requirement(Component label, Qualification state) {
        public Requirement(Component label, boolean met) {
            this(label, met ? Qualification.MET : Qualification.UNMET);
        }

        public boolean met() { return state == Qualification.MET; }
    }

    record Snapshot(List<Requirement> requirements, int elapsed, Qualification qualification) {
        static final Snapshot EMPTY = new Snapshot(List.of(), 0, Qualification.UNMET);
        boolean ready() { return qualification == Qualification.MET && elapsed >= STABILITY_TICKS; }

        net.sprocketgames.clockwork.core.menu.DetailsMenu.ChecklistState display() {
            int checks = 0;
            for (int index = 0; index < requirements.size(); index++) {
                if (requirements.get(index).met()) {
                    checks |= 1 << index;
                }
            }
            return new net.sprocketgames.clockwork.core.menu.DetailsMenu.ChecklistState(checks, elapsed / 20,
                    qualification == Qualification.UNLOADED);
        }
    }

    @FunctionalInterface
    public interface Rules {
        List<Requirement> check(ServerLevel level, TownHallData.Settlement settlement);
    }
}
