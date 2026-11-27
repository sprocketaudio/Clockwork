package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import org.jspecify.annotations.Nullable;

import static net.sprocketgames.clockwork.colonies.ForgeCatalog.FIRST_INPUT;
import static net.sprocketgames.clockwork.colonies.ForgeCatalog.FUEL_SLOT;

final class WorkplaceSupplyWork {
    private static final int CHECK_TICKS = 5;
    private static final int RETRY_TICKS = 40;
    private static final int RESTOCK_BELOW = 32;
    private static final int BLOCKED_RETRY_TICKS = 200;

    private WorkplaceSupplyWork() {}

    static boolean beginSelf(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility forge,
                             ColoniesData.@Nullable Facility currentWarehouse, long now) {
        int capacity = WorkerCargo.DELIVERY_THRESHOLD + worker.workBonus(level, forge.kind().skillId(), GolemBonus.CARGO);
        return beginSelf(level, worker, data, forge, currentWarehouse, WorkplaceSupplies.ALL_REPAIR_SUPPLIES, capacity, now);
    }

    static boolean beginRepair(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                               ColoniesData.Facility station, int supplies, long now) {
        int capacity = WorkerCargo.DELIVERY_THRESHOLD + worker.workBonus(level, station.kind().skillId(), GolemBonus.CARGO);
        return beginSelf(level, worker, data, station, null, supplies, capacity, now);
    }

    private static boolean beginSelf(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility forge,
                                     ColoniesData.@Nullable Facility currentWarehouse, int repairMask, int capacity, long now) {
        if (data.supplyJourney(worker.getUUID()) != null || !data.maySupply(level, forge.id(), worker.getUUID(), now)
                || !data.workerCargo(worker.getUUID()).isEmpty()) {
            return false;
        }
        if (currentWarehouse != null) {
            for (int position = 0; position < currentWarehouse.level(); position++) {
                var id = currentWarehouse.hauler(position);
                if (id != null && level.getEntity(id) instanceof MiniatureGolem hauler && HaulerWork.readyForSupplies(level, data, hauler)) {
                    int haulCapacity = HaulerWork.capacity(level, hauler);
                    var load = stockFor(level, currentWarehouse, forge, haulCapacity, false, repairMask);
                    if (load != null && (load.urgent() || load.count() >= haulCapacity)) return false;
                }
            }
            return begin(level, worker, data, currentWarehouse, forge, capacity, true, repairMask, now);
        }
        // The metallurgist can top up on a trip already at the Warehouse or fetch stock when smelting stops.
        if (forge.canSmelt(level)) return false;
        var warehouses = data.warehouses(forge.settlement()).stream()
                .filter(warehouse -> ProducerWork.available(level, warehouse))
                .sorted(nearWorker(worker)).toList();
        for (var warehouse : warehouses) {
            if (begin(level, worker, data, warehouse, forge, capacity, false, repairMask, now)) {
                return true;
            }
        }
        return false;
    }

    static boolean beginHaul(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                             ColoniesData.Facility warehouse, int capacity, long now) {
        if (data.supplyJourney(worker.getUUID()) != null) {
            return false;
        }
        var forges = Stream.concat(data.producers(warehouse.settlement()).stream(), data.repairStations(warehouse.settlement()).stream())
                .filter(forge -> forge.plot() != null && data.maySupply(level, forge.id(), worker.getUUID(), now))
                .sorted(nearWorker(worker)).toList();
        for (var forge : forges) {
            if (begin(level, worker, data, warehouse, forge, capacity, false, WorkplaceSupplies.ALL_REPAIR_SUPPLIES, now)) {
                return true;
            }
        }
        return false;
    }

    static boolean beginForgePickup(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                    ColoniesData.Facility warehouse, ColoniesData.Facility forge, int capacity, long now) {
        var id = worker.getUUID();
        var source = HaulerWork.pickupKey(forge);
        if (source == null || data.supplyJourney(id) != null || !data.maySupply(level, forge.id(), id, now)
                || !begin(level, worker, data, warehouse, forge, capacity, true, WorkplaceSupplies.ALL_REPAIR_SUPPLIES, now)) {
            return false;
        }
        data.supplyJourney(id).pickup = source;
        data.claim(source, id, now + RETRY_TICKS);
        return true;
    }

    private static boolean begin(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                 ColoniesData.Facility warehouse, ColoniesData.Facility forge, int capacity,
                                 boolean alreadyDelivering, int repairMask, long now) {
        var stock = stockFor(level, warehouse, forge, capacity, alreadyDelivering, repairMask);
        if (stock == null) return false;
        if (!eligibleForge(level, forge) || !destinationAccess(level, worker, forge, data.assignment(worker.getUUID()) == forge)) {
            data.recordSkip(worker.getUUID(), destinationIssue(level, worker, forge), forge);
            return false;
        }
        if (!alreadyDelivering && !stock.urgent()
                && (data.assignment(worker.getUUID()) != warehouse || stock.count() < capacity)) return false;
        if (!reach(level, worker, warehouse, 1)) {
            data.recordSkip(worker.getUUID(), "route_blocked", warehouse);
            return false;
        }
        var id = worker.getUUID();
        data.claimSupply(forge.id(), id, now + RETRY_TICKS);
        var journey = new Journey(warehouse.id(), forge.id(), capacity, State.TO_STOCK);
        journey.backhaul = alreadyDelivering;
        journey.repairMask = repairMask;
        data.setSupplyJourney(id, journey);
        return true;
    }

    static boolean tick(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.@Nullable Facility assignment) {
        UUID id = worker.getUUID();
        var journey = data.supplyJourney(id);
        var load = data.supply(id);
        if (load == null && (journey == null || !data.workerCargo(id).isEmpty())) {
            if (journey != null) cancel(worker, data);
            return false;
        }
        long now = level.getGameTime();
        if (journey != null && journey.state == State.COOLDOWN) {
            if (now >= journey.nextCheck) {
                data.cancelSupplyJourney(id);
            }
            return false;
        }
        if (worker.condition(level) <= 0) {
            worker.getNavigation().stop();
            return true;
        }
        if (journey == null) {
            journey = new Journey(data.supplySource(id), load.forge(), 0, load.returning() ? State.RETURN : State.TO_FORGE);
            data.setSupplyJourney(id, journey);
        }
        double speed = load != null && assignment != null && assignment.kind() == FacilityKind.WAREHOUSE
                ? 1 + worker.workBonus(level, HaulerWork.SKILL, GolemBonus.LOADED_SPEED) / 100.0 : 1;
        boolean readyForApproach = journey.state == State.TO_FORGE && journey.route != null
                && worker.getNavigation().isDone() && !FacilityVisit.exiting(level, worker);
        if (now < journey.nextCheck && !readyForApproach) {
            if (journey.route != null && ProducerWork.following(level, worker, journey.route, speed)) {
                worker.recordActiveWork(level, 1);
            }
            return true;
        }
        journey.route = null;
        journey.nextCheck = now + CHECK_TICKS;
        worker.showCargo(data.cargo(id));
        var warehouse = data.facility(journey.warehouse);
        var forge = data.facility(journey.forge);
        var settlement = worker.settlement(level);
        boolean eligibleDestination = forge != null && forge.settlement().equals(settlement) && eligibleForge(level, forge)
                && (assignment == forge || assignment != null && (assignment == warehouse || forge.kind() == FacilityKind.REPAIR_STATION));
        boolean ownWorkplace = forge != null && assignment == forge;
        boolean access = eligibleDestination && journey.state != State.RETURN && destinationAccess(level, worker, forge, ownWorkplace);
        if (journey.pickup != null) {
            if (access && journey.pickup.equals(HaulerWork.pickupKey(forge)) && data.mayClaim(journey.pickup, id, now)) {
                data.claim(journey.pickup, id, now + RETRY_TICKS);
            } else {
                data.cancelPickup(journey.pickup, id);
                journey.pickup = null;
            }
        }
        switch (journey.state) {
            case TO_STOCK -> {
                if (ownWorkplace && !journey.backhaul && forge.canSmelt(level)) {
                    cancel(worker, data);
                } else if (!access) {
                    data.recordSkip(id, eligibleDestination ? "route_blocked" : destinationIssue(level, worker, forge), forge);
                    retry(worker, data, journey, now);
                } else if (warehouse == null || !warehouse.settlement().equals(settlement) || !ProducerWork.available(level, warehouse)) {
                    data.recordSkip(id, "building_unavailable", warehouse);
                    retry(worker, data, journey, now);
                } else if (!data.maySupply(level, journey.forge, id, now)) {
                    data.recordSkip(id, "request_changed", forge);
                    retry(worker, data, journey, now);
                } else if (journey.progress.stalled(worker.position(), now)) {
                    data.recordSkip(id, "route_blocked", warehouse);
                    retry(worker, data, journey, now);
                    FacilityVisit.leave(level, worker);
                } else if (FacilityVisit.nearSite(level, worker, warehouse)) {
                    data.claimSupply(journey.forge, id, now + RETRY_TICKS);
                    if (!FacilityVisit.enter(level, worker, warehouse, speed)
                            || !handle(level, worker, journey, warehouse, now, false)) {
                        journey.nextCheck = now + 1;
                        return true;
                    }
                    var stock = stockFor(level, warehouse, forge, journey.capacity, journey.backhaul, journey.repairMask);
                    if (stock == null || !data.collectSupplies(id, warehouse, forge, stock)) {
                        data.recordSkip(id, "stock_changed", forge);
                        retry(worker, data, journey, now);
                    } else {
                        journey.state = State.TO_FORGE;
                        journey.progress.reset();
                        worker.showCargo(data.cargo(id));
                    }
                    FacilityVisit.leave(level, worker);
                } else if (reach(level, worker, warehouse, speed)) {
                    journey.route = ProducerWork.entrance(warehouse);
                    data.claimSupply(journey.forge, id, now + RETRY_TICKS);
                } else {
                    data.recordSkip(id, "route_blocked", warehouse);
                    retry(worker, data, journey, now);
                }
            }
            case TO_FORGE -> {
                var point = access && !ownWorkplace ? ProducerWork.claimTransferPoint(level, worker, forge) : null;
                if (load == null) {
                    cancel(worker, data);
                } else if (!access) {
                    data.recordSkip(id, eligibleDestination ? "route_blocked" : destinationIssue(level, worker, forge), forge);
                    if (eligibleDestination) {
                        journey.blockedDelivery = true;
                        data.deferSupply(journey.forge, now + BLOCKED_RETRY_TICKS);
                    }
                    returnLoad(id, data, journey);
                } else if (!data.resumeSupply(level, journey.forge, id, now) || data.cargoContents(id).stream().noneMatch(stack ->
                        canUnload(level, forge, stack, load))) {
                    data.recordSkip(id, "request_changed", forge);
                    returnLoad(id, data, journey);
                } else if (ownWorkplace
                        ? FacilityVisit.nearSite(level, worker, forge) && FacilityVisit.enter(level, worker, forge, speed)
                        : point != null && ProducerWork.atTransferPoint(level, worker, point)) {
                    if (point != null) ProducerWork.faceTransferBuilding(worker, forge, point);
                    if (!handle(level, worker, journey, forge, now, true)) {
                        journey.nextCheck = now + 1;
                        return true;
                    }
                    int blazeBefore = forge.kind() == FacilityKind.FORGE ? forge.inventory().getItem(ForgeCatalog.BLAZE_SLOT).getCount() : 0;
                    int moved = data.unloadSupplies(id, stack -> unload(level, forge, stack, load));
                    if (moved > 0 && assignment == warehouse) {
                        if (forge.kind() == FacilityKind.FORGE
                                && moved > forge.inventory().getItem(ForgeCatalog.BLAZE_SLOT).getCount() - blazeBefore) {
                            data.markForgeHaulerSupply(forge);
                        }
                        ColonyAchievements.suppliesDelivered(level, worker, forge.settlement());
                    }
                    if (data.workerCargo(id).isEmpty()) {
                        var pickup = journey.pickup != null ? journey.pickup : HaulerWork.pickupKey(forge);
                        cancel(worker, data);
                        boolean collecting = warehouse != null && assignment == warehouse
                                && HaulerWork.resumeForgePickup(level, worker, data, warehouse, forge, pickup, now);
                        if (!collecting && point != null) FacilityVisit.beginTransferExit(data, worker, forge, point);
                    } else {
                        if (point != null) FacilityVisit.beginTransferExit(data, worker, forge, point);
                        data.recordSkip(id, "supply_rejected", forge);
                        returnLoad(id, data, journey);
                    }
                    worker.showCargo(data.cargo(id));
                } else {
                    journey.handlingUntil = 0;
                    if (!journey.progress.stalled(worker.position(), now)
                            && approachDelivery(level, worker, forge, journey, point, ownWorkplace, speed, now)) {
                        return true;
                    }
                    worker.reportBlockedRoute(forge.id(), forge.displayName());
                    data.recordSkip(id, "route_blocked", forge);
                    journey.blockedDelivery = true;
                    data.deferSupply(journey.forge, now + BLOCKED_RETRY_TICKS);
                    returnLoad(id, data, journey);
                }
            }
            case RETURN -> {
                var storage = data.facility(journey.returnTo);
                if (storage != null && journey.progress.stalled(worker.position(), now)) {
                    data.recordSkip(id, "route_blocked", storage);
                    journey.blockedReturn = storage.id();
                    journey.retryReturnAt = now + BLOCKED_RETRY_TICKS;
                    storage = null;
                }
                if (!canReturn(level, storage, settlement, data.workerCargo(id))) {
                    var blocked = now < journey.retryReturnAt ? journey.blockedReturn : null;
                    storage = returnWarehouse(level, worker, data, warehouse, settlement, blocked, speed);
                    journey.returnTo = storage == null ? null : storage.id();
                    journey.progress.reset();
                }
                if (storage == null) {
                    worker.getNavigation().stop();
                    journey.nextCheck = now + RETRY_TICKS;
                } else if (FacilityVisit.nearSite(level, worker, storage)) {
                    if (!FacilityVisit.enter(level, worker, storage, speed)
                            || !handle(level, worker, journey, storage, now, true)) {
                        journey.nextCheck = now + 1;
                        return true;
                    }
                    data.unloadSupplies(id, storage.inventory()::addItem);
                    worker.showCargo(data.cargo(id));
                    FacilityVisit.leave(level, worker);
                    if (data.workerCargo(id).isEmpty()) {
                        if (journey.blockedDelivery) data.deferSupply(journey.forge, now + BLOCKED_RETRY_TICKS);
                        cancel(worker, data);
                    }
                } else if (reach(level, worker, storage, speed)) {
                    journey.route = ProducerWork.entrance(storage);
                } else {
                    data.recordSkip(id, "route_blocked", storage);
                    journey.blockedReturn = storage.id();
                    journey.retryReturnAt = now + BLOCKED_RETRY_TICKS;
                    journey.returnTo = null;
                    journey.progress.reset();
                    journey.nextCheck = now + RETRY_TICKS;
                }
            }
        }
        return true;
    }

    private static boolean approachDelivery(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility workplace,
                                            Journey journey, @Nullable Vec3 point, boolean ownWorkplace, double speed, long now) {
        if (!ownWorkplace && point == null) {
            worker.getNavigation().stop();
            return true;
        }
        if (ownWorkplace ? FacilityVisit.nearSite(level, worker, workplace)
                : ProducerWork.stepToTransferPoint(level, worker, workplace, point, speed)) {
            journey.nextCheck = now + 1;
            return true;
        }
        var waypoint = ownWorkplace ? ProducerWork.entrance(workplace) : ProducerWork.transferWaypoint(workplace, point);
        if (!ProducerWork.travel(level, worker, waypoint, speed, workplace)) return false;
        journey.route = waypoint;
        return true;
    }

    private static boolean handle(ServerLevel level, MiniatureGolem worker, Journey journey, ColoniesData.Facility facility,
                                  long now, boolean depositing) {
        worker.getNavigation().stop();
        FacilityVisit.showHandling(level, worker, facility, depositing);
        if (journey.handlingUntil == 0) {
            journey.handlingUntil = now + FacilityVisit.HANDLING_TICKS;
        }
        if (now < journey.handlingUntil) {
            return false;
        }
        journey.handlingUntil = 0;
        return true;
    }

    private static void cancel(MiniatureGolem worker, ColoniesData data) {
        worker.getNavigation().stop();
        data.cancelSupplyJourney(worker.getUUID());
    }

    private static void retry(MiniatureGolem worker, ColoniesData data, Journey journey, long now) {
        cancel(worker, data);
        journey.state = State.COOLDOWN;
        journey.nextCheck = now + RETRY_TICKS;
        data.setSupplyJourney(worker.getUUID(), journey);
    }

    private static void returnLoad(UUID worker, ColoniesData data, Journey journey) {
        if (journey.pickup != null) {
            data.cancelPickup(journey.pickup, worker);
            journey.pickup = null;
        }
        data.sendSuppliesBack(worker);
        journey.state = State.RETURN;
        journey.progress.reset();
    }

    private static ColoniesData.@Nullable Facility returnWarehouse(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                                                  ColoniesData.@Nullable Facility source, @Nullable UUID settlement,
                                                                  @Nullable UUID blocked, double speed) {
        var cargo = data.workerCargo(worker.getUUID());
        if (source != null && !source.id().equals(blocked) && canReturn(level, source, settlement, cargo) && reach(level, worker, source, speed)) {
            worker.clearWorkWarning();
            return source;
        }
        if (settlement != null) {
            var warehouses = data.warehouses(settlement).stream().filter(candidate -> ProducerWork.available(level, candidate))
                    .sorted(nearWorker(worker)).toList();
            boolean hasSpace = false;
            for (var warehouse : warehouses) {
                if (cargo.canDeposit(warehouse.inventory())) {
                    hasSpace = true;
                    if (warehouse != source && !warehouse.id().equals(blocked) && reach(level, worker, warehouse, speed)) {
                        worker.clearWorkWarning();
                        return warehouse;
                    }
                }
            }
            if (!hasSpace && !warehouses.isEmpty()) {
                var warehouse = warehouses.getFirst();
                worker.reportFullStorage(warehouse.id(), warehouse.displayName());
            }
        }
        return null;
    }

    private static boolean canReturn(ServerLevel level, ColoniesData.@Nullable Facility warehouse, @Nullable UUID settlement, WorkerCargo cargo) {
        return warehouse != null && warehouse.settlement().equals(settlement)
                && ProducerWork.available(level, warehouse) && cargo.canDeposit(warehouse.inventory());
    }

    private static boolean reach(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, double speed) {
        var entrance = ProducerWork.entrance(facility);
        return FacilityVisit.nearSite(level, worker, facility) || ProducerWork.following(level, worker, entrance, speed)
                || ProducerWork.travel(level, worker, facility, speed);
    }

    private static Comparator<ColoniesData.Facility> nearWorker(MiniatureGolem worker) {
        return Comparator.<ColoniesData.Facility>comparingDouble(facility ->
                worker.distanceToSqr(Vec3.atBottomCenterOf(ProducerWork.entrance(facility))))
                .thenComparing(ColoniesData.Facility::id);
    }

    private static boolean eligibleForge(ServerLevel level, ColoniesData.Facility forge) {
        if (!ProducerWork.available(level, forge)) return false;
        if (forge.kind() == FacilityKind.REPAIR_STATION) return true;
        var worker = forge.worker();
        return worker != null && GolemRecords.get(level).canStaff(worker, forge.settlement())
                && level.getEntity(worker) instanceof MiniatureGolem golem && golem.isAlive() && golem.condition(level) > 0;
    }

    private static boolean destinationAccess(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility workplace, boolean ownWorkplace) {
        return ownWorkplace ? worker.canApproachWaypoint(ProducerWork.entrance(workplace))
                : ProducerWork.transferPoint(level, worker, workplace) != null;
    }

    private static String destinationIssue(ServerLevel level, MiniatureGolem carrier, ColoniesData.@Nullable Facility forge) {
        if (forge == null || !ProducerWork.available(level, forge)) return "building_unavailable";
        if (!destinationAccess(level, carrier, forge, ColoniesData.get(level).assignment(carrier.getUUID()) == forge)) return "route_blocked";
        var worker = forge.worker();
        if (worker != null && level.getEntity(worker) instanceof MiniatureGolem golem && golem.condition(level) == 0) {
            return "worker_broken";
        }
        return "supply_unavailable";
    }

    private static @Nullable Stock stockFor(ServerLevel level, ColoniesData.Facility warehouse, ColoniesData.Facility destination,
                                             int capacity, boolean backhaul, int repairMask) {
        var primary = destination.kind() == FacilityKind.FORGE ? findForgeStock(level, warehouse, destination, capacity) : null;
        return WorkplaceSupplies.plan(level, warehouse, destination, capacity, backhaul, repairMask, primary);
    }

    private static boolean canUnload(ServerLevel level, ColoniesData.Facility destination, ItemStack stack, ColoniesData.SupplyDestination load) {
        int slot = load.directSlot(stack);
        return slot >= 0 ? WorkplaceSupplies.accepts(level, destination, slot, stack)
                : destination.kind() == FacilityKind.FORGE && !suitableSlots(level, destination, stack, load.isFuel(stack)).isEmpty();
    }

    private static ItemStack unload(ServerLevel level, ColoniesData.Facility destination, ItemStack stack, ColoniesData.SupplyDestination load) {
        int slot = load.directSlot(stack);
        if (slot >= 0) return WorkplaceSupplies.insert(level, destination, slot, stack);
        return destination.kind() == FacilityKind.FORGE ? insert(level, destination, stack, load.isFuel(stack)) : stack;
    }

    private static @Nullable Stock findForgeStock(ServerLevel level, ColoniesData.Facility warehouse,
                                              ColoniesData.Facility forge, int capacity) {
        var levels = ForgeWork.supplyLevels(level, forge);
        boolean urgent = !forge.canSmelt(level);
        if (forge.focuses().size() > 1) {
            return findFocusedForgeStock(level, warehouse, forge, capacity, levels, urgent);
        }
        var material = levels.materials() < RESTOCK_BELOW
                ? findItem(level, warehouse, forge, capacity, false, -1, List.of()) : ItemStack.EMPTY;
        var fuel = levels.fuel() < RESTOCK_BELOW
                ? findItem(level, warehouse, forge, capacity, true, -1, List.of(material)) : ItemStack.EMPTY;
        if (material.isEmpty()) return fuel.isEmpty() ? null : new Stock(List.of(fuel), fuel, List.of(), urgent);
        if (fuel.isEmpty() || capacity < 2) return new Stock(List.of(material), ItemStack.EMPTY, List.of(), urgent);

        var recipe = ForgeCatalog.resolve(level, material).orElseThrow();
        long spareHeat = levels.spareHeat();
        long needed = (long) material.getCount() * recipe.cookingTicks() - spareHeat;

        int fuelTicks = ForgeCatalog.fuelTicks(level, fuel);
        // Reserve enough fuel for the ingredients that fit beside it, then use any spare room for fuel.
        long fuelForMaterial = Math.ceilDiv(needed, fuelTicks);
        long fuelForFullLoad = Math.ceilDiv((long) capacity * recipe.cookingTicks() - spareHeat,
                (long) recipe.cookingTicks() + fuelTicks);
        int fuelSlotSize = itemsPerSlot(fuel);
        int fuelLimit = Math.min(fuel.getCount(), (WorkerCargo.SLOTS - 1) * fuelSlotSize);
        long targetFuel = Math.max(1, Math.min(fuelForMaterial, fuelForFullLoad));
        int fuelCount = (int) Math.min(targetFuel, Math.min(fuelLimit, capacity - 1));
        int remainingSlots = WorkerCargo.SLOTS - Math.ceilDiv(fuelCount, fuelSlotSize);
        int materialSlotSize = itemsPerSlot(material);
        int materialCount = Math.min(material.getCount(), Math.min(capacity - fuelCount, remainingSlots * materialSlotSize));
        int fuelSlots = WorkerCargo.SLOTS - Math.ceilDiv(materialCount, materialSlotSize);
        fuelCount = Math.min(fuel.getCount(), Math.min(capacity - materialCount, fuelSlots * fuelSlotSize));

        var selectedFuel = fuel.copyWithCount(fuelCount);
        return new Stock(List.of(material.copyWithCount(materialCount), selectedFuel), selectedFuel, List.of(), urgent);
    }

    private static @Nullable Stock findFocusedForgeStock(ServerLevel level, ColoniesData.Facility warehouse,
                                                         ColoniesData.Facility forge, int capacity,
                                                         ForgeWork.SupplyLevels levels, boolean urgent) {
        var materials = new ArrayList<ItemStack>();
        int slowestRecipe = 0;
        for (int slot = FIRST_INPUT; slot < FIRST_INPUT + forge.focuses().size(); slot++) {
            var current = forge.inventory().getItem(slot);
            if (current.getCount() >= RESTOCK_BELOW) continue;
            var stack = findItem(level, warehouse, forge, capacity, false, slot, List.of());
            if (!stack.isEmpty()) {
                materials.add(stack);
                slowestRecipe = Math.max(slowestRecipe, ForgeCatalog.resolve(level, stack).orElseThrow().cookingTicks());
                urgent |= current.isEmpty();
            }
        }
        var fuel = levels.fuel() < RESTOCK_BELOW
                ? findItem(level, warehouse, forge, capacity, true, -1, materials) : ItemStack.EMPTY;
        if (materials.isEmpty()) return fuel.isEmpty() ? null : new Stock(List.of(fuel), fuel, List.of(), urgent);

        var load = WorkerCargo.EMPTY;
        int fuelCount = 0;
        if (!fuel.isEmpty() && capacity > 1) {
            long ticksPerFuel = ForgeCatalog.fuelTicks(level, fuel);
            long heatShortage = (long) capacity * slowestRecipe - levels.spareHeat();
            int limit = Math.min(Math.min(fuel.getCount(), itemsPerSlot(fuel)), capacity - 1);
            fuelCount = (int) Math.clamp(Math.ceilDiv(heatShortage, ticksPerFuel + slowestRecipe), 1, limit);
            load = java.util.Objects.requireNonNull(load.addComplete(fuel, fuelCount));
        }
        // Give each selected material room on the first pass. Use any space left for larger stacks.
        int[] picked = new int[materials.size()];
        for (int pass = 0; pass < 2; pass++) {
            for (int index = 0; index < materials.size() && load.count() < capacity; index++) {
                var stack = materials.get(index);
                int budget = capacity - load.count();
                if (pass == 0) budget = Math.min(itemsPerSlot(stack), Math.ceilDiv(budget, materials.size() - index));
                int count = Math.min(Math.min(budget, load.room(stack)), stack.getCount() - picked[index]);
                if (count <= 0) continue;
                load = java.util.Objects.requireNonNull(load.addComplete(stack, count));
                picked[index] += count;
            }
        }
        if (!fuel.isEmpty()) {
            int extra = Math.min(fuel.getCount() - fuelCount, Math.min(capacity - load.count(), load.room(fuel)));
            fuelCount += extra;
        }
        var contents = new ArrayList<ItemStack>();
        for (int index = 0; index < materials.size(); index++) {
            if (picked[index] > 0) contents.add(materials.get(index).copyWithCount(picked[index]));
        }
        var selectedFuel = fuel.copyWithCount(fuelCount);
        if (!selectedFuel.isEmpty()) contents.add(selectedFuel);
        return new Stock(contents, selectedFuel, List.of(), urgent);
    }

    private static ItemStack findItem(ServerLevel level, ColoniesData.Facility warehouse, ColoniesData.Facility forge,
                                      int capacity, boolean fuel, int targetSlot, List<ItemStack> excluded) {
        var inventory = warehouse.inventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.isEmpty() || excluded.stream().anyMatch(other -> ItemStack.isSameItemSameComponents(stack, other))) continue;
            var slots = suitableSlots(level, forge, stack, fuel);
            if (targetSlot >= 0 && !slots.contains(targetSlot)) continue;
            int room = slots.stream().mapToInt(input -> space(forge, input, stack)).sum();
            int remaining = Math.min(Math.min(capacity, WorkerCargo.SLOTS * itemsPerSlot(stack)), room);
            if (remaining <= 0) continue;
            int count = 0;
            for (int source = slot; source < inventory.getContainerSize() && count < remaining; source++) {
                var available = inventory.getItem(source);
                if (ItemStack.isSameItemSameComponents(stack, available)) {
                    count += Math.min(available.getCount(), remaining - count);
                }
            }
            return stack.copyWithCount(count);
        }
        return ItemStack.EMPTY;
    }

    private static int itemsPerSlot(ItemStack stack) {
        return Math.min(WorkerCargo.PER_SLOT, stack.getMaxStackSize());
    }

    private static ItemStack insert(ServerLevel level, ColoniesData.Facility forge, ItemStack stack, boolean fuel) {
        var slots = suitableSlots(level, forge, stack, fuel);
        int remaining = stack.getCount();
        for (int index = 0; index < slots.size() && remaining > 0; index++) {
            int slot = slots.get(index);
            int amount = Math.min(space(forge, slot, stack), Math.ceilDiv(remaining, slots.size() - index));
            var inventory = forge.inventory();
            inventory.setItem(slot, stack.copyWithCount(inventory.getItem(slot).getCount() + amount));
            remaining -= amount;
        }
        return stack.copyWithCount(remaining);
    }

    private static List<Integer> suitableSlots(ServerLevel level, ColoniesData.Facility forge, ItemStack stack, boolean fuel) {
        if (stack.isEmpty()) {
            return List.of();
        }
        if (fuel) {
            return ForgeWork.accepts(level, FUEL_SLOT, stack) && space(forge, FUEL_SLOT, stack) > 0
                    ? List.of(FUEL_SLOT) : List.of();
        }
        var recipe = ForgeCatalog.resolve(level, stack).orElse(null);
        if (recipe == null) return List.of();
        var focuses = forge.focuses();
        int focus = focuses.indexOf(recipe.output().getItem());
        if (!focuses.isEmpty() && focus < 0) return List.of();
        if (focuses.size() > 1) {
            int slot = FIRST_INPUT + focus;
            return slot < FIRST_INPUT + forge.level() && space(forge, slot, stack) > 0 ? List.of(slot) : List.of();
        }
        var slots = new ArrayList<Integer>();
        for (int slot = FIRST_INPUT; slot < FIRST_INPUT + forge.level(); slot++) {
            if (space(forge, slot, stack) > 0) {
                slots.add(slot);
            }
        }
        return slots;
    }

    private static int space(ColoniesData.Facility forge, int slot, ItemStack stack) {
        var existing = forge.inventory().getItem(slot);
        return existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)
                ? Math.max(0, Math.min(forge.inventory().getMaxStackSize(), stack.getMaxStackSize()) - existing.getCount()) : 0;
    }

    record Stock(List<ItemStack> contents, ItemStack fuel, List<WorkplaceSupplies.SlotSupply> slots, boolean urgent) {
        int count() {
            return contents.stream().mapToInt(ItemStack::getCount).sum();
        }
    }

    static boolean handling(ColoniesData data, UUID worker, long now) {
        var journey = data.supplyJourney(worker);
        return journey != null && journey.state != State.COOLDOWN && journey.handlingUntil > now;
    }

    static net.sprocketgames.clockwork.core.golem.WorkerActivity.@Nullable Diagnostic diagnostic(ColoniesData data, UUID id) {
        var journey = data.supplyJourney(id);
        if (journey == null || journey.state == State.COOLDOWN) return null;
        UUID destination = switch (journey.state) {
            case TO_STOCK -> journey.warehouse;
            case TO_FORGE -> journey.forge;
            case RETURN -> journey.returnTo;
            case COOLDOWN -> null;
        };
        return WorkplaceDiagnostics.state(journey.state, destination == null ? null : data.facility(destination));
    }

    private enum State { TO_STOCK, TO_FORGE, RETURN, COOLDOWN }

    static final class Journey {
        private long handlingUntil;
        private final DeliveryProgress progress = new DeliveryProgress();
        private boolean blockedDelivery;
        private boolean backhaul;
        private int repairMask;
        final UUID warehouse;
        final UUID forge;
        final int capacity;
        private State state;
        private long nextCheck;
        private @Nullable BlockPos route;
        @Nullable UUID pickup;
        private @Nullable UUID returnTo;
        private @Nullable UUID blockedReturn;
        private long retryReturnAt;

        Journey(UUID warehouse, UUID forge, int capacity, State state) {
            this.warehouse = warehouse;
            this.forge = forge;
            this.capacity = capacity;
            this.state = state;
        }
    }
}
