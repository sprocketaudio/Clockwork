package net.sprocketgames.clockwork.colonies;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.clockwork.core.advancement.ColonyEventTrigger;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;

final class ColonyAchievements {
    private static final Identifier WORKER_ASSIGNED = ClockworkColonies.id("worker_assigned");
    private static final Identifier HAULER_DELIVERY = ClockworkColonies.id("hauler_delivery");
    private static final Identifier MASTER_OF_THE_TRADE = ClockworkColonies.id("master_of_the_trade");
    private static final Identifier JACK_OF_ALL_TRADES = ClockworkColonies.id("jack_of_all_trades");
    private static final Identifier MASTER_OF_ALL_TRADES = ClockworkColonies.id("master_of_all_trades");
    private static final Identifier OVERQUALIFIED = ClockworkColonies.id("overqualified");
    private static final Identifier INDUSTRIAL_REVOLUTION = ClockworkColonies.id("industrial_revolution");
    private static final Identifier FULLY_OPERATIONAL = ClockworkColonies.id("fully_operational");
    private static final Identifier FORGED_IN_COPPER = ClockworkColonies.id("forged_in_copper");
    private static final Set<FacilityKind> PRODUCER_KINDS = Arrays.stream(FacilityKind.values())
            .filter(FacilityKind::produces).collect(Collectors.toUnmodifiableSet());
    private static final Identifier MINING = FacilityKind.MINE.skillId();
    private static final List<Identifier> ALL_TRADES = List.of(MINING, FacilityKind.QUARRY.skillId(),
            FacilityKind.FARM.skillId(), FacilityKind.LUMBERYARD.skillId(), HaulerWork.SKILL);

    private ColonyAchievements() {}

    static void forgedInCopper(ServerLevel level, UUID settlement) {
        ColonyEventTrigger.creditColony(level, settlement, player -> ColonyEventTrigger.fire(player, FORGED_IN_COPPER));
    }

    static void assigned(ServerPlayer player, ColoniesData.Facility facility, MiniatureGolem worker) {
        ColonyEventTrigger.fire(player, WORKER_ASSIGNED);
        worker.recordWorkplaceAssignment(player, facility.id());
        if (facility.kind().produces()) {
            checkFullyOperational(player.level(), facility.settlement());
        }
        if (facility.kind() == FacilityKind.FARM && facility.level() == 1 && worker.hasMastery(player.level(), MINING)
                && ProfessionSkill.level(worker.professionExperience(player.level(), MINING)) == ProfessionSkill.MAX_LEVEL) {
            ColonyEventTrigger.fire(player, OVERQUALIFIED);
        }
    }

    static void workCompleted(ServerLevel level, MiniatureGolem worker, Identifier skill, ColoniesData.Facility facility) {
        boolean delivery = facility.kind() == FacilityKind.WAREHOUSE;
        facilityOperated(level, facility, delivery);
        recordSkill(level, worker, skill, facility.settlement(), delivery);
    }

    static void suppliesDelivered(ServerLevel level, MiniatureGolem worker, UUID settlementId) {
        recordSkill(level, worker, HaulerWork.SKILL, settlementId, false);
    }

    private static void recordSkill(ServerLevel level, MiniatureGolem worker, Identifier skill, UUID settlementId, boolean warehouseDelivery) {
        worker.gainExperience(level, skill);
        worker.recordCompletedWork(level, warehouseDelivery);
        int skillLevel = ProfessionSkill.level(worker.professionExperience(level, skill));
        boolean master = skillLevel == ProfessionSkill.MAX_LEVEL && worker.hasMastery(level, skill);
        if (skillLevel < 3) {
            return;
        }
        int lowestTrade = ALL_TRADES.stream().mapToInt(trade -> ProfessionSkill.level(worker.professionExperience(level, trade)))
                .min().orElseThrow();
        if (!master && lowestTrade < 3) {
            return;
        }
        ColonyEventTrigger.creditColony(level, settlementId, player -> {
            if (master) {
                ColonyEventTrigger.fire(player, MASTER_OF_THE_TRADE);
            }
            if (lowestTrade >= 3) {
                ColonyEventTrigger.fire(player, JACK_OF_ALL_TRADES);
            }
            if (lowestTrade == ProfessionSkill.MAX_LEVEL) {
                ColonyEventTrigger.fire(player, MASTER_OF_ALL_TRADES);
            }
        });
    }

    private static void facilityOperated(ServerLevel level, ColoniesData.Facility facility, boolean delivery) {
        var data = ColoniesData.get(level);
        boolean industry = data.markOperation(facility);
        var settlement = facility.settlement();
        ColonyEventTrigger.creditColony(level, settlement, player -> {
            if (delivery) {
                ColonyEventTrigger.fire(player, HAULER_DELIVERY);
            }
            if (industry) {
                ColonyEventTrigger.fire(player, INDUSTRIAL_REVOLUTION);
            }
        });
    }

    static void checkFullyOperational(ServerLevel level, UUID settlement) {
        var data = ColoniesData.get(level);
        if (data.warehouses(settlement).isEmpty()) {
            return;
        }
        var records = GolemRecords.get(level);
        var staffed = EnumSet.noneOf(FacilityKind.class);
        for (var facility : data.producers(settlement)) {
            var worker = facility.worker();
            if (facility.plot() != null && worker != null && records.canStaff(worker, settlement)) {
                staffed.add(facility.kind());
            }
        }
        if (staffed.containsAll(PRODUCER_KINDS)) {
            ColonyEventTrigger.creditColony(level, settlement, player -> ColonyEventTrigger.fire(player, FULLY_OPERATIONAL));
        }
    }
}
