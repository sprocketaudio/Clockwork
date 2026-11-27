package net.sprocketgames.clockwork.colonies;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import org.jspecify.annotations.Nullable;

final class HaulerWork {
    static final net.minecraft.resources.Identifier SKILL = ClockworkColonies.id("hauling");
    private static final int ITEMS_PER_LEVEL = 12;
    private static final int PICKUP_THRESHOLD = WorkerCargo.DELIVERY_THRESHOLD / 2;
    private static final int CHECK_TICKS = 5;
    private static final int RETRY_TICKS = 40;
    private static final int CLAIM_TICKS = 20;
    private static final int DELIVERY_RETRY_TICKS = 200;

    private HaulerWork() {}

    static int capacity(int skillLevel) {
        return ITEMS_PER_LEVEL * skillLevel;
    }

    static int capacity(ServerLevel level, MiniatureGolem worker) {
        return capacity(ProfessionSkill.level(worker.professionExperience(level, SKILL)))
                + worker.workBonus(level, SKILL, GolemBonus.CARGO);
    }

    static void tick(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility warehouse) {
        UUID id = worker.getUUID();
        var journey = data.haulJourney(id);
        long now = level.getGameTime();
        double travelMultiplier = travelMultiplier(level, worker, data);
        boolean readyForApproach = journey.state == State.TO_PICKUP && journey.activeRoute != null
                && worker.getNavigation().isDone() && !FacilityVisit.exiting(level, worker);
        if (now < journey.nextCheck && !readyForApproach) {
            if (journey.activeRoute != null && warehouse.plot() != null
                    && level.isPositionEntityTicking(warehouse.plot().origin())
                    && ProducerWork.following(level, worker, journey.activeRoute, travelMultiplier)) {
                worker.recordActiveWork(level, 1);
            }
            return;
        }
        journey.activeRoute = null;
        worker.showCargo(data.cargo(id));
        if (!warehouse.settlement().equals(worker.settlement(level))) {
            interrupt(worker, data, journey, now, RETRY_TICKS);
            return;
        }
        if (journey.state != State.TO_WAREHOUSE && !ProducerWork.available(level, warehouse)) {
            data.cancelExport(id);
            data.recordSkip(id, "building_unavailable", warehouse);
            boolean loaded = !data.workerCargo(id).isEmpty();
            interrupt(worker, data, journey, now, loaded ? CHECK_TICKS : RETRY_TICKS);
            if (loaded) journey.state = State.TO_WAREHOUSE;
            return;
        }
        int capacity = capacity(level, worker);
        journey.nextCheck = now + CHECK_TICKS;
        switch (journey.state) {
            case READY -> {
                if (data.exporting(id)) {
                    journey.state = State.TO_TOWN_HALL;
                } else if (data.cargoCount(id) > 0) {
                    journey.state = State.TO_WAREHOUSE;
                } else if (!findPickup(level, worker, data, warehouse, journey, capacity, now)
                        && !WorkplaceSupplyWork.beginHaul(level, worker, data, warehouse, capacity, now)) {
                    if (data.canStartExport(warehouse, now) && TradeWork.plan(level, data, warehouse, capacity) != null
                            && !TradeWork.hallStops(level, worker, warehouse).isEmpty()) {
                        journey.state = State.TO_EXPORT_STOCK;
                        return;
                    }
                    if (data.visit(worker) != null) FacilityVisit.leave(level, worker);
                    journey.nextCheck = now + RETRY_TICKS;
                }
            }
            case TO_PICKUP -> {
                UUID source = journey.source;
                var workplace = journey.workplace == null ? null : data.facility(journey.workplace);
                if (source == null || workplace == null || !eligible(level, worker, data, warehouse, workplace, capacity, now, source, true)) {
                    if (workplace == null) data.recordSkip(id, "worker_unavailable", null);
                    finishPickup(worker, data, journey, now);
                    return;
                }
                if (journey.pickupProgress.stalled(worker.position(), now)) {
                    data.recordSkip(id, "handoff_stalled", workplace);
                    data.deferPickup(source, now + RETRY_TICKS);
                    finishPickup(worker, data, journey, now);
                    return;
                }
                var point = ProducerWork.claimTransferPoint(level, worker, workplace);
                if (point == null && ProducerWork.transferPoint(level, worker, workplace) != null) {
                    worker.getNavigation().stop();
                    journey.handling = false;
                    data.claim(source, id, now + CLAIM_TICKS);
                    return;
                }
                if (point != null && ProducerWork.atTransferPoint(level, worker, point)) {
                    boolean fromGoods = source.equals(workplace.id());
                    if (!fromGoods) {
                        if (!data.journey(source).atHandoff()
                                || !(level.getEntity(source) instanceof MiniatureGolem producer)
                                || !ProducerWork.near(producer, ProducerWork.entrance(workplace))) {
                            journey.handling = false;
                            data.claim(source, id, now + CLAIM_TICKS);
                            return;
                        }
                        data.journey(source).showHandoff(now);
                    }
                    ProducerWork.faceTransferBuilding(worker, workplace, point);
                    if (!handle(level, worker, journey, now)) {
                        data.claim(source, id, now + CLAIM_TICKS);
                        return;
                    }
                    boolean collected = fromGoods ? data.collectGoods(level, workplace, id, warehouse, capacity)
                            : data.collect(level, source, id, warehouse, capacity);
                    if (collected) FacilityVisit.beginTransferExit(data, worker, workplace, point);
                    finishPickup(worker, data, journey, now);
                    if (data.cargoCount(id) < capacity) {
                        findPickup(level, worker, data, warehouse, journey, capacity, now);
                    }
                } else if (point != null && ProducerWork.stepToTransferPoint(level, worker, workplace, point, travelMultiplier)) {
                    journey.handling = false;
                    journey.nextCheck = now + 1;
                    data.claim(source, id, now + CLAIM_TICKS);
                } else if (point != null && ProducerWork.travel(level, worker,
                        ProducerWork.transferWaypoint(workplace, point), travelMultiplier, workplace)) {
                    journey.handling = false;
                    journey.activeRoute = ProducerWork.transferWaypoint(workplace, point);
                    worker.recordActiveWork(level, 1);
                    data.claim(source, id, now + CLAIM_TICKS);
                } else if (!worker.onGround()) {
                    // A jump can finish after navigation stops at the pickup. Resume handling after landing.
                    journey.handlingClock.pause();
                    data.claim(source, id, now + CLAIM_TICKS);
                } else {
                    data.recordSkip(id, "route_blocked", workplace);
                    data.deferPickup(source, now + RETRY_TICKS);
                    finishPickup(worker, data, journey, now);
                }
            }
            case TO_EXPORT_STOCK -> collectExport(level, worker, data, warehouse, journey, capacity, travelMultiplier, now);
            case TO_TOWN_HALL -> deliverExport(level, worker, data, warehouse, journey, travelMultiplier, now);
            case TO_WAREHOUSE -> {
                if (data.workerCargo(id).isEmpty()) {
                    worker.getNavigation().stop();
                    worker.clearWorkWarning();
                    FacilityVisit.leave(level, worker);
                    journey.handling = false;
                    journey.state = State.READY;
                    return;
                }
                var dropOff = findDropOff(level, worker, data, warehouse, journey, travelMultiplier, now);
                if (dropOff == null) {
                    worker.getNavigation().stop();
                    if (data.visit(worker) != null) FacilityVisit.leave(level, worker);
                    journey.handling = false;
                    journey.nextCheck = now + RETRY_TICKS;
                } else if (FacilityVisit.nearSite(level, worker, dropOff)) {
                    worker.resumeRoute(dropOff.id());
                    worker.getNavigation().stop();
                    if (!FacilityVisit.enter(level, worker, dropOff, travelMultiplier)) {
                        journey.nextCheck = now + 1;
                        return;
                    }
                    FacilityVisit.showHandling(level, worker, dropOff, true);
                    if (!handle(level, worker, journey, now, FacilityVisit.HANDLING_TICKS)) {
                        return;
                    }
                    var delivered = data.deliverCargo(level, id, dropOff);
                    if (delivered == ColoniesData.Delivery.EARNED) {
                        ColonyAchievements.workCompleted(level, worker, SKILL, dropOff);
                    }
                    worker.showCargo(data.cargo(id));
                    if (data.cargoCount(id) == 0) {
                        journey.state = State.READY;
                        journey.dropOff = null;
                        journey.deliveryProgress.reset();
                        journey.deferredDropOffs.clear();
                    } else {
                        FacilityVisit.leave(level, worker);
                        journey.nextCheck = now + RETRY_TICKS;
                    }
                } else {
                    journey.handling = false;
                    journey.activeRoute = ProducerWork.entrance(dropOff);
                    worker.recordActiveWork(level, 1);
                }
            }
        }
    }

    private static void collectExport(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                      ColoniesData.Facility warehouse, Journey journey, int capacity, double speed, long now) {
        if (findPickup(level, worker, data, warehouse, journey, capacity, now)) return;
        if (WorkplaceSupplyWork.beginHaul(level, worker, data, warehouse, capacity, now)) {
            reset(worker, data, journey, now, CHECK_TICKS);
            return;
        }
        if (!data.canStartExport(warehouse, now) || TradeWork.plan(level, data, warehouse, capacity) == null
                || TradeWork.hallStops(level, worker, warehouse).isEmpty()) {
            reset(worker, data, journey, now, RETRY_TICKS);
            return;
        }
        if (journey.pickupProgress.stalled(worker.position(), now)) {
            cancelExport(worker, data, warehouse, journey, now);
            return;
        }
        if (FacilityVisit.atEntranceOrVisiting(level, worker, warehouse)) {
            worker.getNavigation().stop();
            if (!FacilityVisit.enter(level, worker, warehouse, speed)) return;
            FacilityVisit.showHandling(level, worker, warehouse, false);
            if (handle(level, worker, journey, now, FacilityVisit.HANDLING_TICKS)) {
                boolean loaded = data.loadExport(level, worker.getUUID(), warehouse, capacity);
                reset(worker, data, journey, now, CHECK_TICKS);
                FacilityVisit.leave(level, worker);
                if (loaded) journey.state = State.TO_TOWN_HALL;
            }
        } else if (ProducerWork.travel(level, worker, warehouse, speed)) {
            journey.activeRoute = ProducerWork.entrance(warehouse);
            worker.recordActiveWork(level, 1);
        } else {
            cancelExport(worker, data, warehouse, journey, now);
        }
    }

    private static void deliverExport(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                      ColoniesData.Facility warehouse, Journey journey, double speed, long now) {
        var id = worker.getUUID();
        if (!data.exporting(id) || TradeWork.quote(level, data.trade(warehouse.settlement()), data.workerCargo(id)) <= 0
                || journey.deliveryProgress.stalled(worker.position(), now)) {
            cancelExport(worker, data, warehouse, journey, now);
            return;
        }
        var targets = TradeWork.hallStops(level, worker, warehouse);
        if (journey.exportStop != null && targets.contains(journey.exportStop)) {
            if (ProducerWork.near(worker, journey.exportStop)) {
                worker.getNavigation().stop();
                worker.playWorkHands(true);
                if (handle(level, worker, journey, now, FacilityVisit.HANDLING_TICKS)) {
                    if (data.sellExport(level, id, warehouse)) {
                        worker.showCargo(data.cargo(id));
                        reset(worker, data, journey, now, CHECK_TICKS);
                    } else {
                        cancelExport(worker, data, warehouse, journey, now);
                    }
                }
                return;
            }
            if (ProducerWork.travel(level, worker, journey.exportStop, speed, null)) {
                journey.activeRoute = journey.exportStop;
                worker.recordActiveWork(level, 1);
                return;
            }
        }
        for (var target : targets) {
            if (ProducerWork.near(worker, target) || ProducerWork.travel(level, worker, target, speed, null)) {
                journey.exportStop = target;
                journey.activeRoute = target;
                return;
            }
        }
        cancelExport(worker, data, warehouse, journey, now);
    }

    private static void cancelExport(MiniatureGolem worker, ColoniesData data, ColoniesData.Facility warehouse,
                                     Journey journey, long now) {
        data.cancelExport(worker.getUUID());
        data.recordSkip(worker.getUUID(), "export_unavailable", warehouse);
        data.deferExport(warehouse, now + DELIVERY_RETRY_TICKS);
        interrupt(worker, data, journey, now, CHECK_TICKS);
        if (data.cargoCount(worker.getUUID()) > 0) journey.state = State.TO_WAREHOUSE;
    }

    private static ColoniesData.@Nullable Facility findDropOff(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                                               ColoniesData.Facility home, Journey journey, double speed, long now) {
        var id = worker.getUUID();
        var cargo = data.workerCargo(id);
        var planned = journey.dropOff == null ? home : data.facility(journey.dropOff);
        if (planned == null || !ProducerWork.available(level, planned)) {
            data.recordSkip(id, "building_unavailable", planned);
        } else if (now >= journey.deferredDropOffs.getOrDefault(planned.id(), Long.MIN_VALUE)) {
            if (!cargo.canDeposit(planned.inventory())) {
                data.recordSkip(id, "warehouse_full", planned);
                worker.reportFullStorage(planned.id(), planned.displayName());
            } else if (!journey.deliveryProgress.stalled(worker.position(), now)
                    && (FacilityVisit.nearSite(level, worker, planned) || ProducerWork.travel(level, worker, planned, speed))) {
                return planned;
            } else {
                data.recordSkip(id, "route_blocked", planned);
                worker.reportBlockedRoute(planned.id(), planned.displayName());
                journey.deferredDropOffs.put(planned.id(), now + DELIVERY_RETRY_TICKS);
            }
        }

        var alternates = data.warehouses(home.settlement()).stream()
                .filter(storage -> storage != planned && now >= journey.deferredDropOffs.getOrDefault(storage.id(), Long.MIN_VALUE)
                        && ProducerWork.available(level, storage) && cargo.canDeposit(storage.inventory()))
                .sorted(Comparator.<ColoniesData.Facility>comparingDouble(storage ->
                        worker.distanceToSqr(Vec3.atBottomCenterOf(ProducerWork.entrance(storage))))
                        .thenComparing(ColoniesData.Facility::id)).toList();
        journey.handling = false;
        journey.dropOff = null;
        journey.deliveryProgress.reset();
        for (var storage : alternates) {
            if (FacilityVisit.nearSite(level, worker, storage) || ProducerWork.travel(level, worker, storage, speed)) {
                journey.dropOff = storage.id();
                return storage;
            }
            journey.deferredDropOffs.put(storage.id(), now + DELIVERY_RETRY_TICKS);
        }
        return null;
    }

    static boolean readyForSupplies(ServerLevel level, ColoniesData data, MiniatureGolem worker) {
        var id = worker.getUUID();
        var journey = data.currentHaulJourney(id);
        return worker.isAlive() && worker.condition(level) > 0 && !RepairWork.inProgress(data, id)
                && (journey == null || journey.state == State.READY || journey.state == State.TO_EXPORT_STOCK)
                && data.workerCargo(id).isEmpty() && data.supplyJourney(id) == null;
    }

    private static double travelMultiplier(ServerLevel level, MiniatureGolem worker, ColoniesData data) {
        return data.workerCargo(worker.getUUID()).isEmpty() ? 1.0
                : 1 + worker.workBonus(level, SKILL, GolemBonus.LOADED_SPEED) / 100.0;
    }

    private static boolean handle(ServerLevel level, MiniatureGolem worker, Journey journey, long now) {
        worker.playWorkHands(false);
        return handle(level, worker, journey, now, CHECK_TICKS);
    }

    private static boolean handle(ServerLevel level, MiniatureGolem worker, Journey journey, long now, int handlingTicks) {
        if (!journey.handling) {
            worker.getNavigation().stop();
            journey.handlingClock.start(now, handlingTicks);
            journey.handling = true;
        } else if (journey.handlingClock.active(now)) {
            worker.recordActiveWork(level, 1);
        }
        journey.handling = !journey.handlingClock.advance(now, MaintenanceSettings.speedMultiplier(worker.lubrication(level)));
        if (journey.handling) {
            journey.nextCheck = now + 1;
        }
        return !journey.handling;
    }

    private static boolean findPickup(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility warehouse,
                                      Journey journey, int capacity, long now) {
        var options = data.producers(warehouse.settlement()).stream()
                .filter(workplace -> eligible(level, worker, data, warehouse, workplace, capacity, now, pickupKey(workplace), false))
                .sorted(Comparator.<ColoniesData.Facility>comparingLong(workplace -> workplace.pickupOrder(now))
                        .thenComparingDouble(workplace ->
                        worker.distanceToSqr(Vec3.atBottomCenterOf(ProducerWork.entrance(workplace))))
                        .thenComparing(ColoniesData.Facility::id)).toList();
        for (var workplace : options) {
            if (workplace.kind() == FacilityKind.FORGE && data.workerCargo(worker.getUUID()).isEmpty()
                    && FacilityVisit.nearSite(level, worker, warehouse)
                    && WorkplaceSupplyWork.beginForgePickup(level, worker, data, warehouse, workplace, capacity, now)) {
                return true;
            }
            var point = ProducerWork.claimTransferPoint(level, worker, workplace);
            if (point == null && ProducerWork.transferPoint(level, worker, workplace) != null) continue;
            double speed = travelMultiplier(level, worker, data);
            if (point != null) {
                var waypoint = ProducerWork.transferWaypoint(workplace, point);
                if (ProducerWork.atTransferPoint(level, worker, point)
                        || ProducerWork.stepToTransferPoint(level, worker, workplace, point, speed)
                        || ProducerWork.travel(level, worker, waypoint, speed, workplace)) {
                    claimPickup(worker, data, journey, workplace, now, java.util.Objects.requireNonNull(pickupKey(workplace)));
                    journey.activeRoute = waypoint;
                    return true;
                }
            }
            data.recordSkip(worker.getUUID(), "route_blocked", workplace);
            data.deferPickup(java.util.Objects.requireNonNull(pickupKey(workplace)), now + RETRY_TICKS);
        }
        return false;
    }

    static boolean resumeForgePickup(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility warehouse,
                                     ColoniesData.Facility forge, @Nullable UUID source, long now) {
        if (source == null || !eligible(level, worker, data, warehouse, forge, capacity(level, worker), now, source, true)) {
            return false;
        }
        claimPickup(worker, data, data.haulJourney(worker.getUUID()), forge, now, source);
        return true;
    }

    static @Nullable UUID pickupKey(ColoniesData.Facility workplace) {
        return workplace.goodsCount() > 0 ? workplace.id() : workplace.worker();
    }

    private static void claimPickup(MiniatureGolem worker, ColoniesData data, Journey journey, ColoniesData.Facility workplace,
                                    long now, UUID source) {
        worker.clearWorkWarning();
        journey.source = source;
        journey.workplace = workplace.id();
        data.claim(source, worker.getUUID(), now + CLAIM_TICKS);
        journey.state = State.TO_PICKUP;
        journey.pickupProgress.reset();
    }

    private static boolean eligible(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility warehouse,
                                    ColoniesData.Facility workplace, int capacity, long now, @Nullable UUID source, boolean inTransit) {
        var id = worker.getUUID();
        if (source == null || !data.mayClaim(source, id, now)) return false;
        if (source.equals(workplace.id())) {
            if (workplace.goodsCount() == 0 || !inTransit && !workplace.goodsReady(now, WorkerCargo.DELIVERY_THRESHOLD)) return false;
            if (!ProducerWork.available(level, workplace)) {
                data.recordSkip(id, "building_unavailable", workplace);
                return false;
            }
            return data.canCollectGoods(workplace, id, warehouse, capacity);
        }
        if (!source.equals(workplace.worker()) || data.supply(source) != null
                || (data.cargoCount(source) < PICKUP_THRESHOLD && !data.deliveryPending(level, source))) return false;
        String issue;
        if (!ProducerWork.available(level, workplace)) {
            issue = "building_unavailable";
        } else if (!(level.getEntity(source) instanceof MiniatureGolem producer) || !producer.isAlive()) {
            issue = "worker_unavailable";
        } else if (producer.condition(level) == 0) {
            issue = "worker_broken";
        } else if (RepairWork.inProgress(data, source)) {
            issue = "worker_repair";
        } else if (!data.journey(source).allowsPickup() || !FacilityVisit.nearSite(level, producer, workplace)) {
            return false;
        } else if (data.canCollect(source, id, warehouse, capacity)) {
            return true;
        } else {
            issue = "pickup_no_space";
        }
        data.recordSkip(id, issue, workplace);
        return false;
    }

    private static void finishPickup(MiniatureGolem worker, ColoniesData data, Journey journey, long now) {
        interrupt(worker, data, journey, now, CHECK_TICKS);
        if (data.cargoCount(worker.getUUID()) > 0) {
            journey.state = State.TO_WAREHOUSE;
        }
    }

    private static void interrupt(MiniatureGolem worker, ColoniesData data, Journey journey, long now, int delay) {
        worker.getNavigation().stop();
        reset(worker, data, journey, now, delay);
    }

    static void reset(MiniatureGolem worker, ColoniesData data, Journey journey, long now, int delay) {
        if (journey.source != null) {
            data.cancelPickup(journey.source, worker.getUUID());
            journey.source = null;
            journey.workplace = null;
        }
        journey.state = State.READY;
        journey.nextCheck = now + delay;
        journey.handling = false;
        journey.activeRoute = null;
        journey.pickupProgress.reset();
        journey.deliveryProgress.reset();
        journey.dropOff = null;
        journey.exportStop = null;
    }

    static boolean handling(ColoniesData data, UUID worker) {
        var journey = data.currentHaulJourney(worker);
        return journey != null && journey.handling;
    }

    static net.sprocketgames.clockwork.core.golem.WorkerActivity.Diagnostic diagnostic(ColoniesData data, UUID id,
                                                                                   ColoniesData.Facility warehouse) {
        var journey = data.currentHaulJourney(id);
        if (journey == null || journey.state == State.READY) return WorkplaceDiagnostics.state(State.READY, null);
        var destination = journey.state == State.TO_WAREHOUSE ? journey.dropOff == null ? warehouse : data.facility(journey.dropOff)
                : journey.workplace == null ? null : data.facility(journey.workplace);
        return WorkplaceDiagnostics.state(journey.state, destination);
    }

    private enum State { READY, TO_PICKUP, TO_WAREHOUSE, TO_EXPORT_STOCK, TO_TOWN_HALL }

    static final class Journey {
        private State state = State.READY;
        private long nextCheck;
        private final WorkClock handlingClock = new WorkClock();
        private boolean handling;
        private @Nullable BlockPos activeRoute;
        private @Nullable BlockPos exportStop;
        private final DeliveryProgress pickupProgress = new DeliveryProgress();
        private final DeliveryProgress deliveryProgress = new DeliveryProgress();
        private @Nullable UUID dropOff;
        private final Map<UUID, Long> deferredDropOffs = new HashMap<>();
        private @Nullable UUID source;
        private @Nullable UUID workplace;

        void cargoEdited(long now) { nextCheck = Math.min(nextCheck, now); }
    }
}
