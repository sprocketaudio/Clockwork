package net.sprocketgames.clockwork.colonies;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement.Qualification;
import net.sprocketgames.clockwork.core.townhall.TownHallData;

final class ColonyMilestones {
    private ColonyMilestones() {}

    static List<TownHallAdvancement.Requirement> check(ServerLevel level, TownHallData.Settlement settlement) {
        var data = ColoniesData.get(level);
        var records = GolemRecords.get(level);
        var producers = data.producers(settlement.id());
        var warehouses = data.warehouses(settlement.id()).stream()
                .filter(warehouse -> ProducerWork.withinTerritory(level, warehouse, settlement)).toList();
        var workers = records.colonyMembers(settlement.id());
        if (settlement.level() == 1) {
            return List.of(
                    staffed(level, settlement, records, producers, 3),
                    require("warehouse", !warehouses.isEmpty()),
                    require("workplace_two", upgradedWorkplaces(level, settlement, producers, warehouses, 2) >= 1),
                    require("skill_two", skilledGolems(workers, 2) >= 1));
        }
        return List.of(
                staffed(level, settlement, records, producers, 5),
                require("warehouse_hauler", warehouses.stream().anyMatch(ColoniesData.Facility::hasAssignedHauler)),
                require("workplaces_three", upgradedWorkplaces(level, settlement, producers, warehouses, 3) >= 2),
                require("forge_supplied", data.hasHaulerSuppliedProduction(settlement.id())),
                require("skill_three", skilledGolems(workers, 3) >= 3),
                require("master", workers.stream().anyMatch(ColonyMilestones::isMaster)));
    }

    private static TownHallAdvancement.Requirement require(String name, boolean met) {
        return new TownHallAdvancement.Requirement(Component.translatable("clockwork_colonies.milestone." + name), met);
    }

    private static long upgradedWorkplaces(ServerLevel level, TownHallData.Settlement settlement,
                                            List<ColoniesData.Facility> producers, List<ColoniesData.Facility> warehouses,
                                            int requiredLevel) {
        return Stream.concat(producers.stream(), warehouses.stream())
                .filter(facility -> facility.level() >= requiredLevel && ProducerWork.withinTerritory(level, facility, settlement))
                .count();
    }

    private static long skilledGolems(List<GolemRecords.Entry> workers, int requiredLevel) {
        int threshold = ProfessionSkill.minimumExperience(requiredLevel);
        return workers.stream().filter(worker -> worker.experience().values().stream().anyMatch(xp -> xp >= threshold)).count();
    }

    private static boolean isMaster(GolemRecords.Entry worker) {
        int threshold = ProfessionSkill.minimumExperience(ProfessionSkill.MAX_LEVEL);
        return worker.mastered().stream().anyMatch(skill -> ProfessionSkill.mastery(skill) != null
                && worker.experience().getOrDefault(skill, 0) >= threshold);
    }

    private static TownHallAdvancement.Requirement staffed(ServerLevel level, TownHallData.Settlement settlement,
                                                            GolemRecords records, List<ColoniesData.Facility> producers, int required) {
        int staffed = 0;
        int unloaded = 0;
        for (var workplace : producers) {
            var workerId = workplace.worker();
            if (workerId == null || !records.canStaff(workerId, settlement.id())
                    || !ProducerWork.withinTerritory(level, workplace, settlement)) {
                continue;
            }
            if (!ProducerWork.loaded(level, workplace)) {
                unloaded++;
                continue;
            }
            var origin = workplace.plot().origin();
            if (FacilityBlock.find(level, origin, level.getBlockState(origin)) != workplace) {
                continue;
            }
            var entity = level.getEntity(workerId);
            if (entity == null) {
                unloaded++;
            } else if (entity instanceof MiniatureGolem worker && worker.isAlive()) {
                staffed++;
            }
        }
        var qualification = staffed >= required ? Qualification.MET
                : staffed + unloaded >= required ? Qualification.UNLOADED : Qualification.UNMET;
        return new TownHallAdvancement.Requirement(Component.translatable("clockwork_colonies.milestone.producers", required), qualification);
    }
}
