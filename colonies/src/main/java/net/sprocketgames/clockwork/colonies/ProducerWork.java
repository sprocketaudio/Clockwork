package net.sprocketgames.clockwork.colonies;

import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.WorkplaceToolWear;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class ProducerWork implements WorkerActivity {
    private static final int WORK_TICKS = 100;
    private static final int RETRY_TICKS = 40;
    private static final int CHECK_TICKS = 5;
    private static final int SUPPLY_GRACE_TICKS = 60;
    private static final long PICKUP_TRAVEL_TICKS = (long) Math.ceil(120 / MiniatureGolem.SCALE);
    private static final double TRAVEL_SPEED = 1.15;
    private static final double TRANSFER_FRONT_CLEARANCE = 0.14;
    private static final double TRANSFER_REACH = 0.06;
    ProducerWork() {
    }

    @Override
    public void tick(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        UUID id = worker.getUUID();
        var workplace = data.assignment(id);
        if (worker.condition(level) > 0) {
            if (workplace != null && FacilityVisit.recoverAdjacentWarehouseChest(level, worker, data)) return;
            if (FacilityVisit.exiting(level, worker)) FacilityVisit.leave(level, worker);
        }
        if (workplace != null && RepairWork.tick(level, worker, data, workplace)) {
            return;
        }
        if (WorkplaceSupplyWork.tick(level, worker, data, workplace)) {
            return;
        }
        if (workplace == null) {
            if (worker.condition(level) > 0 && data.visit(worker) != null) {
                FacilityVisit.leave(level, worker);
            }
            return;
        }
        if (workplace.kind() == FacilityKind.WAREHOUSE) {
            HaulerWork.tick(level, worker, data, workplace);
            return;
        }
        var journey = data.journey(id);
        long now = level.getGameTime();
        if (journey.state == State.WAIT_FOR_HAULER && journey.handoffUntil > now && !data.workerCargo(id).isEmpty()) {
            worker.playWorkHands(true);
        }
        if (journey.state == State.WORK) {
            tickWork(level, worker, data, workplace, journey, now);
            return;
        }
        if (now < journey.nextCheck) {
            return;
        }
        journey.nextCheck = now + CHECK_TICKS;
        worker.showCargo(data.workerCargo(id).representative());
        if (!workplace.settlement().equals(worker.settlement(level)) || !available(level, workplace)) {
            worker.getNavigation().stop();
            journey.move(State.TO_WORKPLACE, now + RETRY_TICKS);
            return;
        }

        BlockPos home = entrance(workplace);
        switch (journey.state) {
            case TO_WORKPLACE, RETURN_WITH_CARGO -> {
                if (FacilityVisit.nearSite(level, worker, workplace)) {
                    worker.getNavigation().stop();
                    if (!data.workerCargo(id).isEmpty()) {
                        if (journey.state == State.RETURN_WITH_CARGO && near(worker, home)) {
                            journey.move(State.WAIT_FOR_WAREHOUSE, now + RETRY_TICKS);
                        } else {
                            beginDelivery(level, worker, data, workplace, journey, now);
                        }
                    } else if (beginGoodsDelivery(level, worker, data, workplace, journey, now, !hasUsableOutputs(level, workplace))) {
                        return;
                    } else if (workplace.kind() != FacilityKind.FORGE && !hasUsableOutputs(level, workplace)) {
                        if (beginRestock(level, worker, data, workplace, journey, now)) return;
                        journey.nextCheck = now + RETRY_TICKS;
                    } else if (!FacilityVisit.enter(level, worker, workplace, 1)) {
                        journey.nextCheck = now + 1;
                    } else {
                        journey.move(State.WORK, now + CHECK_TICKS);
                        journey.workOrigin = workplace.plot().origin();
                        journey.workEnd = footprintEnd(workplace);
                        journey.workHome = home;
                        journey.nextSupplyCheck = now + SUPPLY_GRACE_TICKS;
                        if (journey.resumeCycle) {
                            journey.clock.resume(now);
                            journey.resumeCycle = false;
                        } else {
                            startCycle(level, worker, workplace, journey, now);
                        }
                    }
                } else if (!travel(level, worker, workplace)) {
                    journey.nextCheck = now + RETRY_TICKS;
                }
            }
            case LEAVING_FOR_DELIVERY -> {
                if (!FacilityVisit.leave(level, worker)) {
                    journey.nextCheck = now + 1;
                } else if (data.hasPickup(level, id, now) && !near(worker, home)) {
                    if (!travel(level, worker, workplace)) {
                        sendToWarehouse(level, worker, data, workplace, journey, now);
                    }
                } else {
                    dispatchAtEntrance(level, worker, data, workplace, journey, now);
                }
            }
            case WAIT_FOR_WAREHOUSE -> {
                if (near(worker, home)) {
                    dispatchAtEntrance(level, worker, data, workplace, journey, now);
                } else {
                    journey.move(State.RETURN_WITH_CARGO, now);
                }
            }
            case WAIT_FOR_HAULER -> {
                if (!data.deliveryPending(level, id)) {
                    journey.move(State.TO_WORKPLACE, now);
                } else if (now >= journey.pickupDeadline || !data.hasPickup(level, id, now) || !near(worker, home)) {
                    sendToWarehouse(level, worker, data, workplace, journey, now);
                }
            }
            case TO_WAREHOUSE -> {
                if (data.workerCargo(id).isEmpty()) {
                    worker.getNavigation().stop();
                    worker.clearWorkWarning();
                    FacilityVisit.leave(level, worker);
                    journey.move(State.TO_WORKPLACE, now + 1);
                    return;
                }
                var warehouse = journey.destination == null ? null : data.facility(journey.destination);
                if (warehouse == null || !available(level, warehouse)) {
                    returnWithCargo(worker, journey, now);
                    return;
                }
                if (!data.workerCargo(id).canDeposit(warehouse.inventory())) {
                    worker.reportFullStorage(warehouse.id(), warehouse.displayName());
                    returnWithCargo(worker, journey, now);
                    return;
                }
                if (FacilityVisit.nearSite(level, worker, warehouse)) {
                    worker.getNavigation().stop();
                    if (!FacilityVisit.enter(level, worker, warehouse, 1)) {
                        journey.nextCheck = now + 1;
                        return;
                    }
                    if (journey.handlingUntil == 0) {
                        journey.handlingUntil = now + FacilityVisit.HANDLING_TICKS;
                    }
                    FacilityVisit.showHandling(level, worker, warehouse, true);
                    if (now < journey.handlingUntil) {
                        journey.nextCheck = now + 1;
                        return;
                    }
                    boolean delivered = data.deliver(level, id, warehouse);
                    // A metallurgist can pick up supplies on the return leg after delivering their output.
                    if (!delivered || !WorkplaceSupplyWork.beginSelf(level, worker, data, workplace, warehouse, now)) {
                        FacilityVisit.leave(level, worker);
                    }
                    if (!delivered) {
                        returnWithCargo(worker, journey, now);
                    } else if (data.workerCargo(id).isEmpty()) {
                        worker.showCargo(ItemStack.EMPTY);
                        journey.move(State.TO_WORKPLACE, now);
                    } else {
                        beginDelivery(level, worker, data, workplace, journey, now);
                    }
                } else if (!travel(level, worker, warehouse)) {
                    returnWithCargo(worker, journey, now);
                }
            }
        }
    }

    @Override
    public void suspend(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        var visit = data.visit(worker);
        if (visit != null) visit.release(level, worker, data);
        data.suspendJourney(worker.getUUID());
    }

    @Override
    public void retire(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        data.dropUnassignedCargo(level, worker);
        data.retire(worker.getUUID());
    }

    private static int workInterval(ColoniesData.Facility workplace) {
        return switch (workplace.kind()) {
            case MINE, QUARRY -> WORK_TICKS;
            case HUSBANDRY -> HusbandryWork.WORK_TICKS;
            default -> GrowerWork.STEP_TICKS;
        };
    }

    private static void startCycle(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility workplace, Journey journey, long now) {
        if (workplace.kind() == FacilityKind.FORGE) {
            return;
        }
        journey.clock.start(now, workInterval(workplace));
        var skill = workplace.kind().skillId();
        journey.workRate = 1 + worker.workBonus(level, skill, GolemBonus.WORK_SPEED) / 100.0;
        if (workplace.kind().growsPlants() && workplace.growth() < GrowerWork.RIPE) {
            journey.workRate *= 1 + worker.workBonus(level, skill, GolemBonus.GROWTH_SPEED) / 100.0;
        }
    }

    private static void tickWork(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                 ColoniesData.Facility workplace, Journey journey, long now) {
        var clock = journey.clock;
        // Only consecutive entity ticks with the workplace loaded advance the work clock.
        if (!level.isPositionEntityTicking(journey.workHome) || !level.hasChunksAt(journey.workOrigin, journey.workEnd)) {
            clock.pause();
            journey.lastForgeTick = Long.MIN_VALUE;
            return;
        }
        if (!FacilityVisit.working(level, worker, workplace) && !FacilityVisit.resume(level, worker, workplace)) {
            clock.pause();
            journey.lastForgeTick = Long.MIN_VALUE;
            if (data.visit(worker) == null || !FacilityVisit.nearSite(level, worker, workplace)) {
                journey.move(State.TO_WORKPLACE, now);
            }
            return;
        }
        UUID id = worker.getUUID();
        if (now >= journey.nextCheck || (journey.canWork && clock.nearlyDone())
                || journey.workInventoryRevision != workplace.inventoryRevision()) {
            journey.nextCheck = now + CHECK_TICKS;
            if (!workplace.settlement().equals(worker.settlement(level)) || !available(level, workplace)) {
                clock.pause();
                journey.lastForgeTick = Long.MIN_VALUE;
                journey.workInventoryRevision = -1;
                return;
            }
            journey.workInventoryRevision = workplace.inventoryRevision();
            if (workplace.kind() == FacilityKind.FORGE) {
                journey.forgePlan = ForgeWork.plan(level, workplace);
                journey.canWork = journey.forgePlan != null;
                workplace.setGoodsBlocked(journey.forgePlan != null && journey.forgePlan.operations().stream()
                        .mapToInt(operation -> operation.output().getCount()).sum() > GoodsBuffer.CAPACITY - workplace.goodsCount());
            } else {
                journey.canWork = hasUsableOutputs(level, workplace);
                workplace.setGoodsBlocked(journey.canWork
                        && worker.workYield(level, workplace.kind().skillId()) > GoodsBuffer.CAPACITY - workplace.goodsCount());
            }
            journey.canWork &= !workplace.goodsBlocked();
            if (data.deliveryPending(level, id) || (!data.workerCargo(id).isEmpty()
                    && (!journey.canWork || data.hasPickup(level, id, now)))) {
                journey.resumeCycle = clock.remaining() > 0 && data.hasManualCargo(id);
                beginDelivery(level, worker, data, workplace, journey, now);
                return;
            }
            if (beginGoodsDelivery(level, worker, data, workplace, journey, now, !journey.canWork)) return;
            if (journey.canWork && workplace.kind().growsPlants() && workplace.growth() == 0) {
                GrowerWork.startGrowth(level, worker, workplace);
            }
        }
        if (beginRestock(level, worker, data, workplace, journey, now)) return;
        if (!journey.canWork) {
            clock.pause();
            journey.lastForgeTick = Long.MIN_VALUE;
            return;
        }
        journey.lastWorkTick = now;
        FacilityVisit.showWork(level, worker, workplace);
        if (workplace.kind() == FacilityKind.FORGE) {
            long lastTick = journey.lastForgeTick;
            journey.lastForgeTick = now;
            if (lastTick == now - 1 && journey.forgePlan != null) {
                var result = ForgeWork.advance(level, worker, data, workplace, journey.forgePlan);
                if (result != Result.GROWING) {
                    handleResult(level, worker, data, workplace, journey, now, result);
                    journey.workInventoryRevision = -1;
                }
                worker.recordActiveWork(level, 1);
            }
            return;
        }
        double speed = journey.workRate * MaintenanceSettings.speedMultiplier(worker.lubrication(level));
        if (clock.active(now)) {
            if (ProductionBoost.supports(workplace.kind())) {
                var boost = ProductionBoost.settings(level).timed(workplace.kind());
                if (ProductionBoost.spendTick(level, worker, workplace, boost)) {
                    double bonus = boost.speedPercent() / 100.0;
                    if (!workplace.kind().growsPlants()) {
                        speed *= 1 + bonus;
                    } else if (workplace.growth() < GrowerWork.RIPE) {
                        journey.extraGrowthWork += Math.min(clock.remaining(), speed) * bonus;
                    }
                }
            }
            worker.recordActiveWork(level, 1);
        }
        if (!clock.advance(now, speed)) {
            return;
        }
        var result = switch (workplace.kind()) {
            case MINE, QUARRY -> MinerWork.produce(level, worker, data, workplace);
            case FARM, LUMBERYARD -> {
                int extraSteps = (int) ((journey.extraGrowthWork + 1e-7) / GrowerWork.STEP_TICKS);
                journey.extraGrowthWork = Math.max(0, journey.extraGrowthWork - extraSteps * GrowerWork.STEP_TICKS);
                var grown = GrowerWork.advance(level, worker, data, workplace, extraSteps);
                if (workplace.growth() >= GrowerWork.RIPE) journey.extraGrowthWork = 0;
                yield grown;
            }
            case HUSBANDRY -> HusbandryWork.produce(level, worker, data, workplace);
            default -> Result.BLOCKED;
        };
        handleResult(level, worker, data, workplace, journey, now, result);
    }

    private static boolean beginRestock(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                        ColoniesData.Facility workplace, Journey journey, long now) {
        if (journey.nextSupplyCheck == 0) journey.nextSupplyCheck = now + SUPPLY_GRACE_TICKS;
        if (now < journey.nextSupplyCheck) return false;
        journey.nextSupplyCheck = now + RETRY_TICKS;
        if (!WorkplaceSupplyWork.beginSelf(level, worker, data, workplace, null, now)) return false;
        journey.interruptWork(now);
        return true;
    }

    private static void handleResult(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace,
                                     Journey journey, long now, Result result) {
        var clock = journey.clock;
        var id = worker.getUUID();
        if (result == Result.PRODUCED) {
            int toolSlot = workplace.kind().workplaceToolSlot();
            if (toolSlot >= 0) {
                var tool = workplace.inventory().getItem(toolSlot);
                WorkplaceToolWear.completedCycle(level, worker, tool);
                workplace.inventory().setChanged();
            }
            ColonyAchievements.workCompleted(level, worker, workplace.kind().skillId(), workplace);
            if (workplace.kind().growsPlants()) {
                GrowerWork.startGrowth(level, worker, workplace);
            }
            worker.showCargo(data.workerCargo(id).representative());
        }
        if (!data.workerCargo(id).isEmpty() && (data.deliveryPending(level, id) || result == Result.CARGO_FULL
                || result == Result.BLOCKED || !hasUsableOutputs(level, workplace))) {
            beginDelivery(level, worker, data, workplace, journey, now);
        } else if (beginGoodsDelivery(level, worker, data, workplace, journey, now, result == Result.BLOCKED || result == Result.CARGO_FULL)) {
            return;
        } else if (result == Result.BLOCKED || result == Result.CARGO_FULL) {
            clock.start(now, workplace.kind().usesPickaxe() ? RETRY_TICKS : workInterval(workplace));
        } else {
            startCycle(level, worker, workplace, journey, now);
        }
    }

    private static boolean hasUsableOutputs(ServerLevel level, ColoniesData.Facility workplace) {
        if (workplace.kind() == FacilityKind.FORGE) {
            return workplace.canSmelt(level);
        }
        for (var output : workplace.outputs(level)) {
            if (output.usable()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<Component> colonyWorkplaces(ServerLevel level, UUID settlement) {
        return WorkplaceDiagnostics.colony(level, settlement);
    }

    @Override
    public @Nullable Diagnostic diagnostic(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        var current = jobDiagnostic(level, worker, data);
        var skip = data.lastLogisticsSkip(worker.getUUID());
        return current == null || skip == null ? current
                : new Diagnostic(current.state(), current.destination(), current.batchProgress(), skip);
    }

    private @Nullable Diagnostic jobDiagnostic(ServerLevel level, MiniatureGolem worker, ColoniesData data) {
        var id = worker.getUUID();
        var repair = RepairWork.diagnostic(data, id);
        if (repair != null) return repair;
        var supply = WorkplaceSupplyWork.diagnostic(data, id);
        if (supply != null) return supply;
        var workplace = data.assignment(id);
        if (workplace == null) return null;
        if (!available(level, workplace)) return WorkplaceDiagnostics.state("workplace_unavailable", workplace);
        if (workplace.kind() == FacilityKind.WAREHOUSE) return HaulerWork.diagnostic(data, id, workplace);
        var journey = data.currentJourney(id);
        var state = journey == null ? State.TO_WORKPLACE : journey.state;
        if ((state == State.TO_WORKPLACE || state == State.WORK)
                && FacilityVisit.nearSite(level, worker, workplace) && !hasUsableOutputs(level, workplace)) {
            return WorkplaceDiagnostics.state("needs_supplies", workplace);
        }
        var destination = switch (state) {
            case TO_WORKPLACE, WORK, RETURN_WITH_CARGO -> workplace;
            case TO_WAREHOUSE -> journey.destination == null ? null : data.facility(journey.destination);
            default -> null;
        };
        var diagnostic = WorkplaceDiagnostics.state(state, destination);
        return new Diagnostic(diagnostic.state(), diagnostic.destination(), batchProgress(level, worker).orElse(-1));
    }

    @Override
    public Optional<Workplace> workplace(ServerLevel level, MiniatureGolem worker) {
        var facility = ColoniesData.get(level).assignment(worker.getUUID());
        if (facility == null) {
            return Optional.empty();
        }
        var kind = facility.kind();
        var skill = kind == FacilityKind.WAREHOUSE ? HaulerWork.SKILL : kind.skillId();
        var plot = facility.plot();
        return Optional.of(new Workplace(facility.displayName(), skill, Component.translatable(skill.toLanguageKey("role")),
                plot == null ? null : plot.origin()));
    }

    @Override
    public void unregister(ServerLevel level, UUID worker) {
        ColoniesData.get(level).retire(worker);
    }

    @Override
    public net.minecraft.world.InteractionResult service(net.minecraft.server.level.ServerPlayer player, MiniatureGolem worker,
                                                        net.minecraft.world.InteractionHand hand) {
        return RepairWork.service(player, worker, hand);
    }

    @Override
    public boolean isServiceItem(ItemStack item) {
        return RepairStock.isSupply(item);
    }

    @Override
    public Optional<Cargo> cargo(ServerLevel level, GolemRecords.Entry golem, @Nullable MiniatureGolem living) {
        var data = ColoniesData.get(level);
        if (golem.settlement().isEmpty() && data.workerCargo(golem.id()).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new CargoAccess(level, data, golem, living));
    }

    private record CargoAccess(ServerLevel level, ColoniesData data, GolemRecords.Entry identity,
                               @Nullable MiniatureGolem living) implements Cargo {
        @Override
        public int slots() { return WorkerCargo.SLOTS; }

        @Override
        public int slotLimit() { return WorkerCargo.PER_SLOT; }

        @Override
        public int capacity() {
            var worker = identity.id();
            var assignment = data.assignment(worker);
            if (assignment == null || assignment.kind() != FacilityKind.WAREHOUSE) {
                return ColoniesData.deliveryThreshold(level, worker);
            }
            if (living != null) return HaulerWork.capacity(level, living);
            var skill = HaulerWork.SKILL;
            var mastery = ProfessionSkill.mastery(skill);
            int bonus = identity.mastered().contains(skill) && mastery != null ? mastery.bonus().forEffect(GolemBonus.CARGO) : 0;
            return HaulerWork.capacity(ProfessionSkill.level(identity.experience().getOrDefault(skill, 0)))
                    + GolemRecords.get(level).startingBonus(worker, GolemBonus.CARGO) + bonus;
        }

        @Override
        public int count() { return data.cargoCount(identity.id()); }

        @Override
        public List<ItemStack> items() { return data.workerCargo(identity.id()).menuSlots(); }

        @Override
        public boolean mayEdit(net.minecraft.server.level.ServerPlayer player) {
            return living != null && living.membership() == GolemRecords.Membership.ADMITTED && living.mayRename(player)
                    && data.supply(identity.id()) == null && !data.exporting(identity.id());
        }

        @Override
        public void update(List<ItemStack> items, int replacedSlot) {
            data.editCargo(level, identity.id(), items, replacedSlot);
            if (living != null) living.showCargo(data.cargo(identity.id()));
        }
    }

    static boolean active(ServerLevel level, ColoniesData data, MiniatureGolem worker, ColoniesData.Facility workplace) {
        var id = worker.getUUID();
        long now = level.getGameTime();
        var visit = data.visit(worker);
        if (!worker.getNavigation().isDone() || visit != null && visit.moving(now)) return true;
        var repair = data.currentRepairJourney(id);
        if (repair != null && repair.inProgress() || WorkplaceSupplyWork.handling(data, id, now)) return true;
        if (workplace.kind() == FacilityKind.WAREHOUSE) return HaulerWork.handling(data, id);
        var journey = data.currentJourney(id);
        return journey != null && switch (journey.state) {
            case WORK -> producing(journey, now) && !workplace.goodsBlocked();
            case TO_WAREHOUSE -> journey.handlingUntil > now;
            case WAIT_FOR_HAULER, WAIT_FOR_WAREHOUSE -> journey.handoffUntil > now;
            default -> false;
        };
    }

    private static boolean producing(@Nullable Journey journey, long now) {
        return journey != null && journey.state == State.WORK && journey.lastWorkTick >= now - 1;
    }

    public static OptionalInt batchProgress(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        UUID id = worker.getUUID();
        var journey = data.currentJourney(id);
        if (!producing(journey, level.getGameTime())) {
            return OptionalInt.empty();
        }
        var workplace = data.assignment(id);
        return workplace == null || workplace.goodsBlocked() ? OptionalInt.empty()
                : OptionalInt.of(Math.min(100, workplace.goodsCount() * 100 / ColoniesData.deliveryThreshold(level, id)));
    }

    public static boolean delivering(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        var journey = data.currentJourney(worker.getUUID());
        return journey != null && data.deliveryPending(level, worker.getUUID()) && journey.state != State.WORK
                && journey.state != State.TO_WORKPLACE;
    }

    private static boolean beginGoodsDelivery(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                              ColoniesData.Facility workplace, Journey journey, long now, boolean partial) {
        var id = worker.getUUID();
        int capacity = ColoniesData.deliveryThreshold(level, id);
        if (workplace.goodsCount() == 0 || !partial && workplace.goodsCount() < capacity
                || !data.workerCargo(id).isEmpty() || data.hasGoodsCollector(level, workplace, now)) {
            return false;
        }
        for (var warehouse : data.warehouses(workplace.settlement())) {
            if (data.collectGoods(level, workplace, id, warehouse, capacity)) {
                worker.showCargo(data.cargo(id));
                beginDelivery(level, worker, data, workplace, journey, now);
                return true;
            }
        }
        return false;
    }

    private static void beginDelivery(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                      ColoniesData.Facility workplace, Journey journey, long now) {
        data.dispatchCargo(worker.getUUID());
        journey.clock.pause();
        if (workplace.kind().growsPlants()) {
            FacilityMarker.sync(level, workplace);
        }
        journey.move(State.LEAVING_FOR_DELIVERY, now);
    }

    private static void dispatchAtEntrance(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace,
                                           Journey journey, long now) {
        if (data.hasPickup(level, worker.getUUID(), now) && near(worker, entrance(workplace))) {
            journey.move(State.WAIT_FOR_HAULER, now + CHECK_TICKS);
            journey.pickupDeadline = now + PICKUP_TRAVEL_TICKS;
            return;
        }
        sendToWarehouse(level, worker, data, workplace, journey, now);
    }

    private static void sendToWarehouse(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace,
                                        Journey journey, long now) {
        if (!canStartPath(worker)) {
            // The exit is clear. Try again on the next tick, as soon as the worker lands.
            journey.nextCheck = now + 1;
            return;
        }
        var carried = data.workerCargo(worker.getUUID());
        if (carried.isEmpty()) {
            worker.getNavigation().stop();
            worker.clearWorkWarning();
            journey.move(State.TO_WORKPLACE, now + 1);
            return;
        }
        worker.showCargo(carried.representative());
        var warehouses = data.warehouses(workplace.settlement()).stream().filter(destination -> available(level, destination))
                .sorted(Comparator.<ColoniesData.Facility>comparingDouble(destination -> worker.distanceToSqr(Vec3.atBottomCenterOf(entrance(destination))))
                        .thenComparing(ColoniesData.Facility::id)).toList();
        boolean hasSpace = false;
        for (var warehouse : warehouses) {
            if (!carried.canDeposit(warehouse.inventory())) {
                continue;
            }
            hasSpace = true;
            BlockPos target = entrance(warehouse);
            if (near(worker, target) || travel(level, worker, warehouse)) {
                worker.clearWorkWarning();
                journey.move(State.TO_WAREHOUSE, now + CHECK_TICKS);
                journey.destination = warehouse.id();
                return;
            }
        }
        if (warehouses.isEmpty()) {
            worker.reportBlockedRoute(workplace.settlement(), FacilityKind.WAREHOUSE.displayName());
        } else if (!hasSpace) {
            var warehouse = warehouses.getFirst();
            worker.reportFullStorage(warehouse.id(), warehouse.displayName());
        }
        returnWithCargo(worker, journey, now);
    }

    private static void returnWithCargo(MiniatureGolem worker, Journey journey, long now) {
        worker.getNavigation().stop();
        journey.move(State.RETURN_WITH_CARGO, now + CHECK_TICKS);
    }

    public static BlockPos entrance(ColoniesData.Facility facility) {
        var plot = facility.plot();
        BlockPos origin = plot.origin();
        var rotation = facility.kind().rotation(plot.facing());
        var layout = facility.kind().layout(plot.compact());
        int width = layout.footprintWidth(rotation);
        int depth = layout.footprintDepth(rotation);
        return switch (plot.facing()) {
            case NORTH -> origin.offset(width / 2, 0, -1);
            case SOUTH -> origin.offset((width - 1) / 2, 0, depth);
            case WEST -> origin.offset(-1, 0, (depth - 1) / 2);
            case EAST -> origin.offset(width, 0, depth / 2);
            default -> throw new IllegalStateException("Workplace facing must be horizontal");
        };
    }

    public static @Nullable Vec3 transferPoint(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var stops = transferStops(worker, facility);
        if (clearTransferApproach(level, worker, facility, stops.preferred)) return stops.preferred;
        return clearTransferApproach(level, worker, facility, stops.alternate) ? stops.alternate : null;
    }

    static @Nullable Vec3 claimTransferPoint(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var stops = transferStops(worker, facility);
        var lanes = facility.handoff();
        var id = worker.getUUID();
        long now = level.getGameTime();
        int first = lanes.heldBy(id, 1, now) || atTransferPoint(level, worker, stops.alternate) ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            int lane = (first + i) % 2;
            var point = lane == 0 ? stops.preferred : stops.alternate;
            if (lanes.available(id, lane, now) && clearTransferApproach(level, worker, facility, point)
                    && clearOfGolems(level, worker, facility, point)) {
                lanes.claim(id, lane, now);
                return point;
            }
        }
        return null;
    }

    private static boolean clearOfGolems(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, Vec3 point) {
        var bounds = worker.getBoundingBox().move(point.subtract(worker.position()));
        var lane = bounds.expandTowards(transferApproach(facility, point).subtract(point)).inflate(TRANSFER_REACH, 0, TRANSFER_REACH);
        return level.getEntitiesOfClass(MiniatureGolem.class, lane, other -> other != worker && other.isAlive()).isEmpty();
    }

    private static TransferStops transferStops(MiniatureGolem worker, ColoniesData.Facility facility) {
        var plot = facility.plot();
        var layout = facility.kind().layout(plot.compact());
        var door = Vec3.atLowerCornerOf(plot.origin()).add(layout.position(FacilityVisit.entranceSourceX(facility), 1,
                -TRANSFER_FRONT_CLEARANCE / CenteredMiniature.SCALE, facility.kind().rotation(plot.facing())));
        var side = Vec3.atLowerCornerOf(plot.facing().getClockWise().getUnitVec3i());
        // Prefer the side opposite the worker's approach from the centre of the entrance block.
        if (Vec3.atBottomCenterOf(entrance(facility)).subtract(door).dot(side) > 0) {
            side = side.reverse();
        }
        // Include the arrival tolerance so a golem can never handle goods inside the entrance lane.
        var offset = side.scale(worker.getBbWidth() * 1.5 + TRANSFER_REACH);
        var preferred = door.add(offset);
        var alternate = door.subtract(offset);
        var waypoint = transferWaypoint(facility, preferred);
        if (waypoint.equals(transferWaypoint(facility, alternate))) {
            // Compact buildings can fit both stops in one block. Give the stop nearest an edge its own lane.
            var centre = Vec3.atBottomCenterOf(waypoint);
            double edge = 0.5 + worker.getBbWidth() / 2.0 + 0.02;
            if (door.subtract(centre).dot(side) >= 0) {
                preferred = preferred.add(side.scale(edge - preferred.subtract(centre).dot(side)));
            } else {
                alternate = alternate.subtract(side.scale(edge + alternate.subtract(centre).dot(side)));
            }
        }
        return new TransferStops(preferred, alternate);
    }

    private record TransferStops(Vec3 preferred, Vec3 alternate) {}

    static Vec3 transferApproach(ColoniesData.Facility facility, Vec3 point) {
        var front = Vec3.atLowerCornerOf(facility.plot().facing().getUnitVec3i());
        var outside = Vec3.atBottomCenterOf(entrance(facility));
        return point.add(front.scale(outside.subtract(point).dot(front))).add(0, outside.y - point.y, 0);
    }

    static BlockPos transferWaypoint(ColoniesData.Facility facility, Vec3 point) {
        return BlockPos.containing(transferApproach(facility, point));
    }

    private static boolean clearTransferApproach(ServerLevel level, MiniatureGolem worker,
                                                 ColoniesData.Facility facility, Vec3 point) {
        var waypoint = transferWaypoint(facility, point);
        if (!level.isPositionEntityTicking(waypoint) || !level.isPositionEntityTicking(BlockPos.containing(point))
                || !worker.canApproachWaypoint(waypoint)) {
            return false;
        }
        var start = Vec3.atBottomCenterOf(waypoint);
        var bounds = worker.getBoundingBox().move(point.subtract(worker.position()));
        var clearance = bounds.setMinY(bounds.minY + 0.02).expandTowards(start.x - point.x, 0, start.z - point.z).deflate(1e-6);
        return !level.getBlockCollisions(worker, clearance).iterator().hasNext();
    }

    static boolean atTransferPoint(ServerLevel level, MiniatureGolem worker, Vec3 point) {
        return worker.onGround() && worker.distanceToSqr(point) <= TRANSFER_REACH * TRANSFER_REACH
                && level.isPositionEntityTicking(BlockPos.containing(point));
    }

    static boolean stepToTransferPoint(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility,
                                       Vec3 point, double speed) {
        if (!worker.onGround() || !worker.getNavigation().isDone() || !level.isPositionEntityTicking(BlockPos.containing(point))
                || (!near(worker, transferWaypoint(facility, point)) && worker.distanceToSqr(point) > 0.64)) {
            return false;
        }
        if (ColoniesData.get(level).visit(worker) == null || FacilityVisit.leave(level, worker)) {
            var previous = worker.position();
            worker.stepAtTravelPace(point, travelSpeed(level, worker, speed), true);
            if (!worker.position().equals(previous)) worker.recordActiveWork(level, 1);
        }
        return true;
    }

    static void faceTransferBuilding(MiniatureGolem worker, ColoniesData.Facility facility, Vec3 point) {
        var front = facility.plot().facing();
        worker.faceWork(point.add(-front.getStepX(), 0, -front.getStepZ()));
    }

    static boolean available(ServerLevel level, ColoniesData.Facility facility) {
        var colony = TownHallData.get(level).settlement(facility.settlement());
        if (colony == null || !withinTerritory(level, facility, colony) || !loaded(level, facility)) {
            return false;
        }
        var origin = facility.plot().origin();
        return FacilityBlock.find(level, origin, level.getBlockState(origin)) == facility;
    }

    static boolean withinTerritory(ServerLevel level, ColoniesData.Facility facility, TownHallData.Settlement colony) {
        var plot = facility.plot();
        return plot != null && plot.dimension().equals(level.dimension().identifier())
                && colony.location().dimension().equals(plot.dimension())
                && colony.contains(plot.origin()) && colony.contains(footprintEnd(facility));
    }

    static boolean loaded(ServerLevel level, ColoniesData.Facility facility) {
        return level.hasChunksAt(facility.plot().origin(), footprintEnd(facility))
                && level.isPositionEntityTicking(entrance(facility));
    }

    private static BlockPos footprintEnd(ColoniesData.Facility facility) {
        var plot = facility.plot();
        var rotation = facility.kind().rotation(plot.facing());
        var layout = facility.kind().layout(plot.compact());
        return plot.origin().offset(layout.footprintWidth(rotation) - 1, 0, layout.footprintDepth(rotation) - 1);
    }

    static boolean near(MiniatureGolem worker, BlockPos pos) {
        return worker.distanceToSqr(Vec3.atBottomCenterOf(pos)) <= 0.64;
    }

    static boolean travel(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility destination) {
        return travel(level, worker, destination, 1.0);
    }

    static boolean travel(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility destination, double travelMultiplier) {
        return travel(level, worker, entrance(destination), travelMultiplier, destination);
    }

    static boolean travel(ServerLevel level, MiniatureGolem worker, BlockPos target, double travelMultiplier,
                                  ColoniesData.@Nullable Facility destination) {
        if (!level.isPositionEntityTicking(target)) {
            return false;
        }
        if (!worker.canApproachWaypoint(target)) {
            reportBlockedRoute(worker, destination);
            return false;
        }
        var navigation = worker.getNavigation();
        var path = navigation.getPath();
        if (path != null && !path.isDone() && path.getTarget().equals(target)) {
            navigation.setSpeedModifier(travelSpeed(level, worker, travelMultiplier));
            return level.isPositionEntityTicking(path.getNextNode().asBlockPos());
        }
        if (!FacilityVisit.leave(level, worker)) {
            return true;
        }
        // GroundPathNavigation cannot create a path while a worker is still stepping off a raised floor.
        if (!canStartPath(worker)) {
            return true;
        }
        var route = navigation.createPath(target, 0);
        if (route == null || !route.canReach()) {
            reportBlockedRoute(worker, destination);
            return false;
        }
        for (int i = 0; i < route.getNodeCount(); i++) {
            if (!level.isPositionEntityTicking(route.getNode(i).asBlockPos())) {
                return false;
            }
        }
        boolean started = navigation.moveTo(route, travelSpeed(level, worker, travelMultiplier));
        if (started && destination != null) {
            worker.resumeRoute(destination.id());
        } else if (!started) {
            reportBlockedRoute(worker, destination);
        }
        return started;
    }

    private static boolean canStartPath(MiniatureGolem worker) {
        return worker.onGround() || worker.isInLiquid() || worker.isPassenger();
    }

    private static void reportBlockedRoute(MiniatureGolem worker, ColoniesData.@Nullable Facility destination) {
        if (destination != null) {
            worker.reportBlockedRoute(destination.id(), destination.displayName());
        }
    }

    static boolean following(ServerLevel level, MiniatureGolem worker, BlockPos target, double travelMultiplier) {
        if (FacilityVisit.exiting(level, worker)) {
            return travel(level, worker, target, travelMultiplier, null);
        }
        var navigation = worker.getNavigation();
        var path = navigation.getPath();
        boolean following = path != null && !path.isDone() && path.getTarget().equals(target) && level.isPositionEntityTicking(target)
                && level.isPositionEntityTicking(path.getNextNode().asBlockPos()) && worker.canApproachWaypoint(target);
        if (following) {
            navigation.setSpeedModifier(travelSpeed(level, worker, travelMultiplier));
        }
        return following;
    }

    static double travelSpeed(ServerLevel level, MiniatureGolem worker, double travelMultiplier) {
        return TRAVEL_SPEED * MaintenanceSettings.speedMultiplier(worker.lubrication(level)) * travelMultiplier;
    }

    private enum State {
        TO_WORKPLACE, WORK, LEAVING_FOR_DELIVERY, TO_WAREHOUSE, RETURN_WITH_CARGO, WAIT_FOR_WAREHOUSE, WAIT_FOR_HAULER
    }

    enum Result { PRODUCED, GROWING, BLOCKED, CARGO_FULL }

    static final class Journey {
        private State state = State.TO_WORKPLACE;
        private long nextCheck;
        private long lastWorkTick = Long.MIN_VALUE;
        private boolean resumeCycle;
        private final WorkClock clock = new WorkClock();
        private BlockPos workOrigin = BlockPos.ZERO;
        private BlockPos workEnd = BlockPos.ZERO;
        private BlockPos workHome = BlockPos.ZERO;
        private long workInventoryRevision = -1;
        private boolean canWork;
        private ForgeWork.@Nullable Plan forgePlan;
        private long lastForgeTick = Long.MIN_VALUE;
        private long nextSupplyCheck;
        private double extraGrowthWork;
        private double workRate = 1.0;
        private long pickupDeadline;
        private long handlingUntil;
        private long handoffUntil;
        private @Nullable UUID destination;

        void move(State state, long nextCheck) {
            this.state = state;
            if (!resumeCycle) extraGrowthWork = 0;
            this.nextCheck = nextCheck;
            destination = null;
            canWork = false;
            workInventoryRevision = -1;
            lastForgeTick = Long.MIN_VALUE;
            handlingUntil = 0;
        }

        void cargoEdited(long now) { nextCheck = Math.min(nextCheck, now); }

        boolean allowsPickup() {
            return state == State.TO_WORKPLACE || state == State.WORK || state == State.LEAVING_FOR_DELIVERY
                    || state == State.WAIT_FOR_HAULER || state == State.WAIT_FOR_WAREHOUSE;
        }

        boolean atHandoff() {
            return state == State.WAIT_FOR_HAULER || state == State.WAIT_FOR_WAREHOUSE;
        }

        void showHandoff(long now) {
            handoffUntil = now + CHECK_TICKS + 1;
        }

        void interruptWork(long now) {
            clock.pause();
            move(State.TO_WORKPLACE, now);
        }
    }
}
