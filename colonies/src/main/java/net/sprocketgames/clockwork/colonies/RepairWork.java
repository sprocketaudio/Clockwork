package net.sprocketgames.clockwork.colonies;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import org.jspecify.annotations.Nullable;

final class RepairWork {
    private static final int RETRY_TICKS = 60;
    private static final int CHECK_TICKS = 5;
    private static final int SERVICE_TICKS = 15 * 20;

    private RepairWork() {}

    static boolean tick(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace) {
        int condition = worker.condition(level);
        int lubrication = worker.lubrication(level);
        boolean needsGears = MaintenanceSettings.needsGears(condition);
        boolean needsLubricant = MaintenanceSettings.needsGrease(lubrication);
        if (!needsGears && !needsLubricant) {
            return false;
        }
        UUID id = worker.getUUID();
        var journey = data.repairJourney(id);
        long now = level.getGameTime();
        if (condition == 0) {
            if (journey.state != State.BROKEN) {
                worker.getNavigation().stop();
                interruptWork(worker, data, workplace, now);
                journey.state = State.BROKEN;
            }
            return true;
        }
        if (now < journey.nextCheck) {
            return journey.state == State.TO_STATION || journey.state == State.SERVICING;
        }
        if (journey.state == State.TO_STATION || journey.state == State.SERVICING) {
            var station = journey.station == null ? null : data.facility(journey.station);
            if (station != null && available(level, station, needsGears, needsLubricant)) {
                if (FacilityVisit.nearSite(level, worker, station)) {
                    worker.getNavigation().stop();
                    if (!FacilityVisit.enter(level, worker, station, 1)
                            || (!FacilityVisit.working(level, worker, station) && !FacilityVisit.resume(level, worker, station))) {
                        journey.serviceClock.pause();
                        journey.nextCheck = now + 1;
                        return true;
                    }
                    if (journey.state == State.TO_STATION) {
                        journey.state = State.SERVICING;
                        journey.serviceClock.start(now, SERVICE_TICKS);
                    }
                    FacilityVisit.showHandling(level, worker, station, false);
                    if (!journey.serviceClock.advance(now, 1)) {
                        journey.nextCheck = now + 1;
                        return true;
                    }
                    var stock = station.inventory();
                    boolean repaired = needsGears && hasSupply(station, RepairStock.GEARS);
                    boolean greased = needsLubricant && hasSupply(station, RepairStock.GREASE);
                    if (repaired) {
                        stock.removeItem(RepairStock.GEARS, 1);
                        condition = MaintenanceSettings.restoredCondition();
                    }
                    if (greased) {
                        stock.removeItem(RepairStock.GREASE, 1);
                        lubrication = MaintenanceSettings.restoredLubrication();
                    }
                    if (repaired || greased) {
                        station.progress().recordProduction(
                                MineCatalog.get(level.getServer()).upgrades(FacilityKind.REPAIR_STATION), null);
                    }
                    worker.setMaintenance(level, condition, lubrication);
                    worker.recordService(level, repaired, greased, false, null);
                    data.clearRepairJourney(id);
                    FacilityVisit.leave(level, worker);
                    return true;
                }
                if (ProducerWork.travel(level, worker, station)) {
                    journey.serviceClock.pause();
                    journey.nextCheck = now + CHECK_TICKS;
                    return true;
                }
            }
            worker.getNavigation().stop();
            journey.state = State.SEEKING;
            journey.station = null;
            journey.nextCheck = now + RETRY_TICKS;
            return false;
        }
        journey.nextCheck = now + RETRY_TICKS;
        var stations = data.repairStations(workplace.settlement()).stream()
                .filter(station -> available(level, station, needsGears, needsLubricant))
                .sorted(Comparator.<ColoniesData.Facility>comparingInt(station ->
                        needsGears && needsLubricant && hasSupply(station, RepairStock.GEARS)
                                && hasSupply(station, RepairStock.GREASE) ? 0 : 1)
                        .thenComparingDouble(station ->
                        worker.distanceToSqr(Vec3.atBottomCenterOf(ProducerWork.entrance(station))))
                        .thenComparing(ColoniesData.Facility::id)).toList();
        for (var station : stations) {
            boolean atStation = FacilityVisit.nearSite(level, worker, station);
            if (atStation || ProducerWork.travel(level, worker, station)) {
                worker.clearWorkWarning();
                interruptWork(worker, data, workplace, now);
                if (atStation) {
                    worker.getNavigation().stop();
                }
                journey.state = State.TO_STATION;
                journey.station = station.id();
                journey.nextCheck = now + CHECK_TICKS;
                return true;
            }
        }
        if (journey.soughtService && data.supplyJourney(id) == null && data.workerCargo(id).isEmpty()) {
            int supplies = (needsGears ? 1 << RepairStock.GEARS : 0) | (needsLubricant ? 1 << RepairStock.GREASE : 0);
            for (var station : data.repairStations(workplace.settlement())) {
                if (ProducerWork.available(level, station)
                        && WorkplaceSupplyWork.beginRepair(level, worker, data, station, supplies, now)) {
                    interruptWork(worker, data, workplace, now);
                    break;
                }
            }
        }
        journey.soughtService = true;
        return false;
    }

    private static boolean available(ServerLevel level, ColoniesData.Facility station, boolean needsGears, boolean needsLubricant) {
        return ((needsGears && hasSupply(station, RepairStock.GEARS))
                || (needsLubricant && hasSupply(station, RepairStock.GREASE)))
                && ProducerWork.available(level, station);
    }

    private static boolean hasSupply(ColoniesData.Facility station, int slot) {
        return RepairStock.accepts(slot, station.inventory().getItem(slot));
    }

    private static void interruptWork(MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace, long now) {
        if (workplace.kind() == FacilityKind.WAREHOUSE) {
            HaulerWork.reset(worker, data, data.haulJourney(worker.getUUID()), now, 0);
        } else {
            data.journey(worker.getUUID()).interruptWork(now);
        }
    }

    static InteractionResult service(ServerPlayer player, MiniatureGolem worker, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var level = player.level();
        if (!RepairStock.isSupply(stack)) {
            return InteractionResult.PASS;
        }
        var settlement = TownHallData.get(level).forOwner(SettlementOwner.of(player));
        if (settlement == null || !settlement.id().equals(worker.settlement(level))
                || !ClaimAccess.canEdit(level, player, hand, worker.blockPosition())) {
            StatusMessage.show(player, Component.translatable("clockwork_colonies.repair.no_access"));
            return InteractionResult.FAIL;
        }
        boolean gears = stack.is(ColoniesContent.GEAR_ASSEMBLY.get());
        int condition = worker.condition(level);
        int lubrication = worker.lubrication(level);
        if (gears ? condition >= MaintenanceSettings.restoredCondition() : lubrication >= MaintenanceSettings.restoredLubrication()) {
            StatusMessage.show(player, Component.translatable(gears ? "clockwork_colonies.repair.gears_not_needed"
                    : "clockwork_colonies.repair.grease_not_needed"));
            return InteractionResult.SUCCESS_SERVER;
        }
        worker.getNavigation().stop();
        ColoniesData.get(level).clearRepairJourney(worker.getUUID());
        worker.setMaintenance(level, gears ? MaintenanceSettings.restoredCondition() : condition,
                gears ? lubrication : MaintenanceSettings.restoredLubrication());
        stack.consume(1, player);
        worker.recordService(level, gears, !gears, gears && condition == 0, player);
        StatusMessage.show(player, Component.translatable(gears ? "clockwork_colonies.repair.restored"
                : "clockwork_colonies.repair.greased"));
        return InteractionResult.SUCCESS_SERVER;
    }

    static boolean inProgress(ColoniesData data, UUID id) {
        var journey = data.currentRepairJourney(id);
        return journey != null && journey.inProgress();
    }

    static net.sprocketgames.clockwork.core.golem.WorkerActivity.@Nullable Diagnostic diagnostic(ColoniesData data, UUID id) {
        var journey = data.currentRepairJourney(id);
        return journey != null && journey.inProgress()
                ? WorkplaceDiagnostics.state(journey.state, journey.station == null ? null : data.facility(journey.station))
                : null;
    }

    private enum State { SEEKING, TO_STATION, SERVICING, BROKEN }

    static final class Journey {
        private State state = State.SEEKING;
        private long nextCheck;
        private final WorkClock serviceClock = new WorkClock();
        private @Nullable UUID station;
        private boolean soughtService;

        boolean targets(UUID station) {
            return inProgress() && station.equals(this.station);
        }

        boolean inProgress() {
            return state == State.TO_STATION || state == State.SERVICING;
        }
    }
}
