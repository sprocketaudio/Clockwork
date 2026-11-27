package net.sprocketgames.clockwork.core.golem;

import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.advancement.ColonyEventTrigger;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import org.jspecify.annotations.Nullable;

final class GolemMilestones {
    private static final double SPIN_RADIUS = 4;

    private GolemMilestones() {}

    static void workCompleted(ServerLevel level, GolemRecords.Entry entry, boolean delivery) {
        var history = entry.history();
        if (history.completedWork < GolemHistory.WORK_TARGET) {
            history.completedWork++;
            GolemRecords.get(level).setDirty();
        }
        if (delivery && history.deliveries < GolemHistory.DELIVERY_TARGET) {
            history.deliveries++;
            GolemRecords.get(level).setDirty();
        }
        var settlement = entry.settlement().orElse(null);
        if (settlement == null) {
            return;
        }
        if (history.completedWork == GolemHistory.WORK_TARGET) {
            credit(level, settlement, "retirement");
        }
        if (delivery && history.deliveries == GolemHistory.DELIVERY_TARGET) {
            credit(level, settlement, "express_delivery");
        }
        if (perfect(entry)) {
            credit(level, settlement, "the_perfect_machine");
        }
    }

    static void workplaceAssigned(ServerPlayer player, GolemRecords.Entry entry, UUID facility) {
        var history = entry.history();
        if (facility.equals(history.lastWorkplace)) {
            return;
        }
        if (history.lastWorkplace != null && history.workplaceChanges < GolemHistory.WORKPLACE_TARGET) {
            history.workplaceChanges++;
        }
        history.lastWorkplace = facility;
        GolemRecords.get(player.level()).setDirty();
        if (history.workplaceChanges == GolemHistory.WORKPLACE_TARGET) {
            ColonyEventTrigger.fire(player, id("its_not_a_phase"));
        }
    }

    static void serviced(ServerLevel level, GolemRecords.Entry entry, boolean repaired, boolean greased,
                         boolean restarted, @Nullable ServerPlayer player) {
        var history = entry.history();
        if (repaired && history.repairs < GolemHistory.REPAIR_TARGET) {
            history.repairs++;
            GolemRecords.get(level).setDirty();
        }
        serviceAward(level, entry, player, greased, "a_well_greased_machine");
        serviceAward(level, entry, player, restarted && player != null, "against_all_odds");
        serviceAward(level, entry, player, repaired && history.repairs == GolemHistory.REPAIR_TARGET, "some_assembly_required");
        serviceAward(level, entry, player, perfect(entry), "the_perfect_machine");
    }

    private static void serviceAward(ServerLevel level, GolemRecords.Entry entry, @Nullable ServerPlayer player,
                                     boolean qualified, String path) {
        if (!qualified) {
            return;
        }
        if (player != null) {
            ColonyEventTrigger.fire(player, id(path));
        } else {
            entry.settlement().ifPresent(settlement -> credit(level, settlement, path));
        }
    }

    private static boolean perfect(GolemRecords.Entry entry) {
        return entry.maintenance().condition() == MaintenanceSettings.maxCondition()
                && entry.maintenance().lubrication() == MaintenanceSettings.maxLubrication()
                && entry.mastered().stream().anyMatch(skill -> ProfessionSkill.mastery(skill) != null
                        && ProfessionSkill.level(entry.experience().getOrDefault(skill, 0)) == ProfessionSkill.MAX_LEVEL);
    }

    static void maintenanceChanged(ServerLevel level, GolemRecords.Entry entry, int previousCondition, int previousLubrication) {
        int condition = entry.maintenance().condition();
        int lubrication = entry.maintenance().lubrication();
        boolean stopped = condition == 0 && previousCondition > 0;
        boolean restarted = condition > 0 && previousCondition == 0;
        var settlement = entry.settlement().orElse(null);
        if (settlement == null || entry.membership() != GolemRecords.Membership.ADMITTED) {
            return;
        }
        if (condition == 0 && lubrication == 0 && (previousCondition > 0 || previousLubrication > 0)) {
            credit(level, settlement, "running_on_fumes");
        }
        if (stopped && ColonyBreakdowns.record(level, settlement, entry.id())) {
            credit(level, settlement, "industrial_accident");
        }
        if (stopped || restarted) {
            rosterChanged(level, settlement);
        }
    }

    static void revived(ServerLevel level, MiniatureGolem worker, GolemRecords.Entry entry, @Nullable ServerPlayer player) {
        entry.settlement().ifPresent(settlement -> rosterChanged(level, settlement));
        if (player == null || entry.membership() != GolemRecords.Membership.WAITING) {
            return;
        }
        var nearby = level.getEntitiesOfClass(MiniatureGolem.class, worker.getBoundingBox().inflate(SPIN_RADIUS), other -> {
            if (other == worker || !other.isAlive() || other.distanceToSqr(worker) > SPIN_RADIUS * SPIN_RADIUS) {
                return false;
            }
            var identity = other.record(level);
            return identity != null && identity.membership() == GolemRecords.Membership.WAITING
                    && identity.settlement().equals(entry.settlement());
        });
        if (nearby.size() >= 4) {
            ColonyEventTrigger.fire(player, id("not_a_single_brain_cell"));
        }
    }

    static void discoveryRecovered(ServerPlayer player) {
        ColonyEventTrigger.fire(player, id("a_second_chance"));
    }

    static void rosterChanged(ServerLevel level, UUID settlementId) {
        var settlement = TownHallData.get(level).settlement(settlementId);
        if (settlement == null) {
            return;
        }
        var workers = GolemRecords.get(level).colonyMembers(settlementId);
        if (workers.size() >= settlement.workerCapacity()) {
            credit(level, settlementId, "the_gangs_all_here");
        }
        if (!workers.isEmpty() && workers.stream().allMatch(entry ->
                entry.form() == GolemRecords.Form.STATUE || entry.history().fullyOxidized)) {
            credit(level, settlementId, "the_green_mile");
        }
        if (workers.size() >= 2 && workers.stream().allMatch(entry -> entry.form() == GolemRecords.Form.LIVING)
                && workers.stream().filter(entry -> entry.maintenance().condition() > 0).count() == 1) {
            credit(level, settlementId, "the_last_cog");
        }
    }

    private static void credit(ServerLevel level, UUID settlement, String path) {
        var event = id(path);
        ColonyEventTrigger.creditColony(level, settlement, player -> ColonyEventTrigger.fire(player, event));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, path);
    }
}
