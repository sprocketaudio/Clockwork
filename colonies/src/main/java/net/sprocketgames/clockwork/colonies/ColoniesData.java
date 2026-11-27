package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;

/** Workplaces and carried items share one save record so a delivery has one authoritative result. */
public final class ColoniesData extends SavedData {
    private static final Codec<ColoniesData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            FacilitySnapshot.CODEC.listOf().fieldOf("facilities").forGetter(data -> data.facilities.values().stream().map(Facility::snapshot).toList()),
            CarriedItem.CODEC.listOf().fieldOf("cargo").forGetter(ColoniesData::savedCargo),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, StringRepresentable.fromEnum(FacilityKind::values).listOf())
                    .optionalFieldOf("produced_kinds", Map.of()).forGetter(ColoniesData::savedProduction),
            UUIDUtil.CODEC.listOf().xmap(Set::copyOf, List::copyOf)
                    .optionalFieldOf("hauler_supplied_production", Set.of()).forGetter(data -> data.haulerSuppliedProduction),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.intRange(0, (1 << FacilityKind.WAREHOUSE.inventorySize) - 1))
                    .optionalFieldOf("warehouse_locks", Map.of()).forGetter(data -> data.warehouseLocks),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, WarehouseStock.RESERVATIONS)
                    .optionalFieldOf("warehouse_reservations", Map.of()).forGetter(ColoniesData::savedWarehouseReservations),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, ColonyTrade.CODEC)
                    .optionalFieldOf("trade", Map.of()).forGetter(data -> data.trade)
    ).apply(instance, ColoniesData::new));
    private static final SavedDataType<ColoniesData> TYPE = new SavedDataType<>(
            ClockworkColonies.id("workplaces"), ColoniesData::new, CODEC);

    private final Map<UUID, Facility> facilities = new HashMap<>();
    private final Map<UUID, EnumMap<FacilityKind, Integer>> latestFacilityNumbers = new HashMap<>();
    private final Map<UUID, List<Facility>> warehousesBySettlement = new HashMap<>();
    private final Map<UUID, List<Facility>> producersBySettlement = new HashMap<>();
    private final Map<UUID, List<Facility>> repairStations = new HashMap<>();
    private final Map<UUID, Facility> assignments = new HashMap<>();
    private final Map<UUID, CarriedItem> cargo = new HashMap<>();
    private final Map<UUID, CarriedItem> recovery = new HashMap<>();
    private final Map<UUID, ProducerWork.Journey> journeys = new HashMap<>();
    private final Map<UUID, HaulerWork.Journey> hauling = new HashMap<>();
    private final Map<UUID, RepairWork.Journey> repairs = new HashMap<>();
    private final Map<MiniatureGolem, FacilityVisit> visits = new WeakHashMap<>();
    private final Map<UUID, PickupClaim> pickups = new HashMap<>();
    private final Map<UUID, Long> deferredPickups = new HashMap<>();
    private final Map<UUID, Component> lastLogisticsSkip = new HashMap<>();
    private final Map<UUID, PickupClaim> supplyClaims = new HashMap<>();
    private final Map<UUID, Long> deferredSupply = new HashMap<>();
    private final Map<UUID, UUID> supplying = new HashMap<>();
    private final Map<UUID, WorkplaceSupplyWork.Journey> supplyJourneys = new HashMap<>();
    private final Map<UUID, EnumSet<FacilityKind>> producedKinds = new HashMap<>();
    private final Set<UUID> haulerSuppliedProduction = new HashSet<>();
    private final Map<UUID, Integer> warehouseLocks = new HashMap<>();
    private final Map<UUID, ColonyTrade> trade = new HashMap<>();
    private final Map<UUID, Long> deferredExports = new HashMap<>();
    private final Map<UUID, Long> smallExports = new HashMap<>();
    private long workplaceRevision;

    public ColoniesData() {
        this(List.of(), List.of(), Map.of(), Set.of(), Map.of(), Map.of(), Map.of());
    }

    private ColoniesData(List<FacilitySnapshot> facilities, List<CarriedItem> cargo,
                         Map<UUID, List<FacilityKind>> producedKinds, Set<UUID> haulerSuppliedProduction,
                         Map<UUID, Integer> warehouseLocks, Map<UUID, Map<Integer, Identifier>> warehouseReservations,
                         Map<UUID, ColonyTrade> trade) {
        this.trade.putAll(trade);
        this.haulerSuppliedProduction.addAll(haulerSuppliedProduction);
        this.warehouseLocks.putAll(warehouseLocks);
        for (var snapshot : facilities) {
            if (snapshot.number > 0) {
                facilityNumbers(snapshot.settlement).merge(snapshot.kind, snapshot.number, Math::max);
            }
        }
        for (var snapshot : facilities) {
            var facility = new Facility(snapshot, warehouseReservations.getOrDefault(snapshot.id, Map.of()));
            addFacility(facility);
            if (facility.worker != null) {
                if (facility.plot == null) {
                    // Older saves could keep a worker attached to a packed workplace.
                    facility.worker = null;
                    setDirty();
                } else {
                    assignments.put(facility.worker, facility);
                }
            }
            if (facility.plot != null) {
                facility.haulers.entrySet().removeIf(slot -> assignments.putIfAbsent(slot.getValue(), facility) != null);
            }
        }
        for (var carried : cargo) {
            if (!carried.contents.isEmpty()) {
                (carried.retired ? recovery : this.cargo).put(carried.worker, carried);
                if (!carried.retired && carried.supply != null && !carried.supply.returning()) {
                    supplying.put(carried.supply.forge(), carried.worker);
                }
            }
        }
        producedKinds.forEach((settlement, kinds) -> productionHistory(settlement).addAll(kinds));
    }

    private Map<UUID, Map<Integer, Identifier>> savedWarehouseReservations() {
        var saved = new HashMap<UUID, Map<Integer, Identifier>>();
        for (var id : warehouseLocks.keySet()) {
            var facility = facilities.get(id);
            if (facility != null) {
                saved.put(id, facility.warehouseReservations());
            }
        }
        return saved;
    }

    private Map<UUID, List<FacilityKind>> savedProduction() {
        var saved = new HashMap<UUID, List<FacilityKind>>();
        producedKinds.forEach((settlement, kinds) -> saved.put(settlement, List.copyOf(kinds)));
        return saved;
    }

    private EnumSet<FacilityKind> productionHistory(UUID settlement) {
        return producedKinds.computeIfAbsent(settlement, ignored -> EnumSet.noneOf(FacilityKind.class));
    }

    boolean markOperation(Facility facility) {
        var kinds = productionHistory(facility.settlement);
        if (facility.kind.produces() && kinds.add(facility.kind)) {
            setDirty();
        }
        return kinds.containsAll(List.of(FacilityKind.MINE, FacilityKind.QUARRY, FacilityKind.FARM, FacilityKind.LUMBERYARD));
    }

    public boolean hasHaulerSuppliedProduction(UUID settlement) {
        return haulerSuppliedProduction.contains(settlement);
    }

    void markForgeHaulerSupply(Facility forge) {
        if (!forge.haulerSupplied && !hasHaulerSuppliedProduction(forge.settlement)) {
            forge.haulerSupplied = true;
            setDirty();
        }
    }

    void markForgeOutput(ServerLevel level, Facility forge) {
        if (forge.haulerSupplied) {
            forge.haulerSupplied = false;
            boolean completed = haulerSuppliedProduction.add(forge.settlement);
            setDirty();
            if (completed) TownHallAdvancement.recheck(level, forge.settlement);
        }
    }

    public static ColoniesData get(ServerLevel level) {
        return get(level.getServer().getDataStorage());
    }

    public static ColoniesData get(SavedDataStorage storage) {
        return storage.computeIfAbsent(TYPE);
    }

    public @Nullable Facility facility(UUID id) {
        return facilities.get(id);
    }

    public @Nullable Facility assignment(UUID worker) {
        return assignments.get(worker);
    }

    long workplaceRevision() {
        return workplaceRevision;
    }

    public List<Facility> warehouses(UUID settlement) {
        return warehousesBySettlement.getOrDefault(settlement, List.of()).stream()
                .filter(facility -> facility.plot != null).toList();
    }

    private void addFacility(Facility facility) {
        facilities.put(facility.id, facility);
        if (facility.kind == FacilityKind.WAREHOUSE) {
            warehousesBySettlement.computeIfAbsent(facility.settlement, ignored -> new ArrayList<>()).add(facility);
        } else if (facility.kind.produces()) {
            producersBySettlement.computeIfAbsent(facility.settlement, ignored -> new ArrayList<>()).add(facility);
        } else if (facility.kind == FacilityKind.REPAIR_STATION) {
            repairStations.computeIfAbsent(facility.settlement, ignored -> new ArrayList<>()).add(facility);
        }
    }

    private EnumMap<FacilityKind, Integer> facilityNumbers(UUID settlement) {
        return latestFacilityNumbers.computeIfAbsent(settlement, ignored -> new EnumMap<>(FacilityKind.class));
    }

    private int nextFacilityNumber(UUID settlement, FacilityKind kind) {
        return facilityNumbers(settlement).merge(kind, 1, Integer::sum);
    }

    List<Facility> producers(UUID settlement) {
        return producersBySettlement.getOrDefault(settlement, List.of());
    }

    List<Facility> repairStations(UUID settlement) {
        return repairStations.getOrDefault(settlement, List.of());
    }

    RepairWork.@Nullable Journey currentRepairJourney(UUID worker) {
        return repairs.get(worker);
    }

    RepairWork.Journey repairJourney(UUID worker) {
        return repairs.computeIfAbsent(worker, ignored -> new RepairWork.Journey());
    }

    void clearRepairJourney(UUID worker) {
        repairs.remove(worker);
    }

    boolean isWaitingForService(ServerLevel level, UUID worker, UUID station) {
        var journey = repairs.get(worker);
        return journey != null && journey.targets(station) && assignments.containsKey(worker)
                && level.getEntity(worker) instanceof MiniatureGolem golem && golem.isAlive() && golem.condition(level) > 0;
    }

    @Nullable FacilityVisit visit(MiniatureGolem worker) {
        return visits.get(worker);
    }

    void setVisit(MiniatureGolem worker, @Nullable FacilityVisit visit) {
        if (visit == null) {
            visits.remove(worker);
        } else {
            visits.put(worker, visit);
        }
    }

    Facility attach(@Nullable UUID requestedId, FacilityKind kind, UUID settlement, Plot plot) {
        if (requestedId == null) {
            var snapshot = new FacilitySnapshot(UUID.randomUUID(), kind, settlement, Optional.of(plot), Optional.empty(),
                    FacilityStock.EMPTY, 0, new ProductionBoost.GrowingState(0, 0), WorkplaceProgress.State.INITIAL, Optional.empty(), Optional.empty(), List.of(),
                    "", nextFacilityNumber(settlement, kind), ForgeWork.State.EMPTY);
            var facility = new Facility(snapshot, Map.of());
            addFacility(facility);
            setDirty();
            return facility;
        }
        var facility = facilities.get(requestedId);
        if (facility == null || facility.kind != kind || !facility.settlement.equals(settlement) || facility.plot != null) {
            throw new IllegalStateException("Cannot attach this workplace");
        }
        facility.plot = plot;
        setDirty();
        return facility;
    }

    void detach(ServerLevel level, Facility facility) {
        release(level, facility);
        for (int slot : List.copyOf(facility.haulers.keySet())) {
            releaseHauler(level, facility, slot);
        }
        facility.plot = null;
        pickups.remove(facility.id);
        deferredPickups.remove(facility.id);
        deferredSupply.remove(facility.id);
        setDirty();
        TownHallAdvancement.recheck(level, facility.settlement);
    }

    public boolean assign(Facility workplace, UUID worker) {
        if (workplace.plot == null || !workplace.kind.produces() || workplace.worker != null || assignments.containsKey(worker)) {
            return false;
        }
        var existing = cargo.get(worker);
        if (existing != null && !workplace.id.equals(existing.workplace)) {
            dispatchCargo(worker);
        }
        workplace.worker = worker;
        assignments.put(worker, workplace);
        workplaceRevision++;
        setDirty();
        return true;
    }

    boolean assignHauler(Facility warehouse, int slot, UUID worker) {
        if (warehouse.plot == null || warehouse.kind != FacilityKind.WAREHOUSE || slot < 0 || slot >= warehouse.level()
                || warehouse.haulers.containsKey(slot) || assignments.containsKey(worker)) {
            return false;
        }
        warehouse.haulers.put(slot, worker);
        assignments.put(worker, warehouse);
        workplaceRevision++;
        setDirty();
        return true;
    }

    boolean releaseHauler(ServerLevel level, Facility warehouse, int slot) {
        UUID worker = warehouse.haulers.remove(slot);
        if (worker == null) {
            return false;
        }
        if (level.getEntity(worker) instanceof MiniatureGolem golem) {
            golem.getNavigation().stop();
            golem.clearWorkWarning();
        }
        releaseWorker(worker);
        return true;
    }

    void release(ServerLevel level, Facility workplace) {
        if (workplace.worker != null && level.getEntity(workplace.worker) instanceof MiniatureGolem worker) {
            worker.getNavigation().stop();
            worker.clearWorkWarning();
            if (worker.condition(level) > 0) {
                FacilityVisit.leave(level, worker);
            }
        }
        boolean hadGrower = workplace.worker != null && workplace.kind.growsPlants();
        release(workplace);
        if (hadGrower) {
            FacilityMarker.sync(level, workplace);
        }
        TownHallAdvancement.recheck(level, workplace.settlement);
    }

    private void release(Facility workplace) {
        if (workplace.worker != null) {
            releaseWorker(workplace.worker);
            workplace.worker = null;
        }
    }

    private void releaseWorker(UUID worker) {
        cancelExport(worker);
        lastLogisticsSkip.remove(worker);
        dispatchCargo(worker);
        cancelSupplyJourney(worker);
        sendSuppliesBack(worker);
        assignments.remove(worker);
        journeys.remove(worker);
        hauling.remove(worker);
        repairs.remove(worker);
        pickups.remove(worker);
        deferredPickups.remove(worker);
        pickups.values().removeIf(claim -> claim.hauler.equals(worker));
        workplaceRevision++;
        setDirty();
    }

    void suspendJourney(UUID worker) {
        lastLogisticsSkip.remove(worker);
        var inbound = supply(worker);
        if (inbound != null) supplying.remove(inbound.forge, worker);
        journeys.remove(worker);
        hauling.remove(worker);
        repairs.remove(worker);
        pickups.remove(worker);
        deferredPickups.remove(worker);
        pickups.values().removeIf(claim -> claim.hauler.equals(worker));
        cancelSupplyJourney(worker);
        workplaceRevision++;
    }

    void recordSkip(UUID worker, String reason, @Nullable Facility facility) {
        var reasonText = Component.translatable("clockwork_colonies.diagnostic.skip." + reason);
        var text = facility == null ? Component.translatable("clockwork_colonies.diagnostic.skipped", reasonText)
                : Component.translatable("clockwork_colonies.diagnostic.skipped_at", facility.displayName(), reasonText);
        lastLogisticsSkip.put(worker, text);
    }

    @Nullable Component lastLogisticsSkip(UUID worker) {
        return lastLogisticsSkip.get(worker);
    }

    ProducerWork.Journey journey(UUID worker) {
        return journeys.computeIfAbsent(worker, id -> new ProducerWork.Journey());
    }

    ProducerWork.@Nullable Journey currentJourney(UUID worker) {
        return journeys.get(worker);
    }

    HaulerWork.@Nullable Journey currentHaulJourney(UUID worker) {
        return hauling.get(worker);
    }

    HaulerWork.Journey haulJourney(UUID worker) {
        return hauling.computeIfAbsent(worker, id -> new HaulerWork.Journey());
    }

    boolean mayClaim(UUID producer, UUID hauler, long now) {
        if (now < deferredPickups.getOrDefault(producer, Long.MIN_VALUE)) return false;
        var claim = pickups.get(producer);
        return claim == null || now >= claim.expires || claim.hauler.equals(hauler);
    }

    void claim(UUID producer, UUID hauler, long expires) {
        pickups.put(producer, new PickupClaim(hauler, expires));
    }

    void cancelPickup(UUID producer, UUID hauler) {
        pickups.computeIfPresent(producer, (id, claim) -> claim.hauler.equals(hauler) ? null : claim);
    }

    void deferPickup(UUID producer, long until) {
        deferredPickups.put(producer, until);
    }

    boolean hasPickup(ServerLevel level, UUID producer, long now) {
        var claim = pickups.get(producer);
        return claim != null && now < claim.expires && level.getEntity(claim.hauler) instanceof MiniatureGolem worker
                && worker.isAlive() && worker.condition(level) > 0 && assignments.containsKey(claim.hauler);
    }

    boolean canCollect(UUID producer, UUID hauler, Facility warehouse, int capacity) {
        var carried = workerCargo(hauler);
        var offered = workerCargo(producer);
        return supply(producer) == null && supply(hauler) == null && !offered.isEmpty() && carried.count() < capacity
                && carried.collect(offered, capacity, forecastDeliveries(warehouse)).collected() != carried;
    }

    private WarehouseStock forecastDeliveries(Facility warehouse) {
        var forecast = ((WarehouseStock) warehouse.inventory).copyForDelivery();
        // The Warehouse has at most three assigned haulers. Include stock already on its way to them.
        for (var worker : warehouse.haulers.values()) {
            var carried = cargo.get(worker);
            if (carried != null && carried.supply == null) carried.contents.transfer(forecast::addItem);
        }
        return forecast;
    }

    boolean collect(ServerLevel level, UUID producer, UUID hauler, Facility warehouse, int capacity) {
        var source = cargo.get(producer);
        var workplace = assignments.get(producer);
        var current = workerCargo(hauler);
        if (source == null || source.supply != null || supply(hauler) != null
                || workplace == null || !workplace.kind.produces() || assignments.get(hauler) != warehouse
                || !warehouse.settlement.equals(workplace.settlement)) {
            return false;
        }
        var pickup = current.collect(source.contents, capacity, forecastDeliveries(warehouse));
        if (pickup.collected() == current) {
            return false;
        }
        cargo.put(hauler, new CarriedItem(hauler, warehouse.id, pickup.collected(), false, true));
        if (pickup.remaining().isEmpty()) {
            cargo.remove(producer);
        } else {
            cargo.put(producer, new CarriedItem(producer, source.workplace, pickup.remaining(), false,
                    source.delivering || pickup.remaining().earnedCount() < pickup.remaining().count()
                            || pickup.remaining().count() >= deliveryThreshold(level, producer)));
        }
        setDirty();
        return true;
    }

    public boolean deliver(ServerLevel level, UUID worker, Facility warehouse) {
        return deliverCargo(level, worker, warehouse) != Delivery.NONE;
    }

    Delivery deliverCargo(ServerLevel level, UUID worker, Facility warehouse) {
        var assignment = assignments.get(worker);
        if (assignment == null || warehouse.kind != FacilityKind.WAREHOUSE || !warehouse.settlement.equals(assignment.settlement)
                || !ProducerWork.available(level, warehouse) || !(level.getEntity(worker) instanceof MiniatureGolem golem)
                || !(FacilityVisit.working(level, golem, warehouse) || ProducerWork.near(golem, ProducerWork.entrance(warehouse)))) {
            return Delivery.NONE;
        }
        var delivered = depositCargo(worker, warehouse);
        if (delivered == Delivery.EARNED) {
            warehouse.progress.recordProduction(MineCatalog.get(level.getServer()).upgrades(warehouse.kind), null);
        }
        return delivered;
    }

    enum Delivery { NONE, MANUAL, EARNED }

    private record PickupClaim(UUID hauler, long expires) {}

    boolean maySupply(ServerLevel level, UUID forge, UUID worker, long now) {
        if (now < deferredSupply.getOrDefault(forge, Long.MIN_VALUE)) return false;
        var carrier = supplying.get(forge);
        if (carrier != null) {
            if (level.getEntity(carrier) instanceof MiniatureGolem golem && golem.isAlive()
                    && golem.condition(level) > 0 && !RepairWork.inProgress(this, carrier)) {
                return false;
            }
            supplying.remove(forge, carrier);
        }
        var claim = supplyClaims.get(forge);
        return claim == null || claim.expires <= now || claim.hauler.equals(worker);
    }

    boolean resumeSupply(ServerLevel level, UUID forge, UUID worker, long now) {
        if (worker.equals(supplying.get(forge))) return true;
        if (!maySupply(level, forge, worker, now)) return false;
        supplying.put(forge, worker);
        return true;
    }

    void deferSupply(UUID forge, long until) {
        deferredSupply.merge(forge, until, Math::max);
    }

    void claimSupply(UUID forge, UUID worker, long expires) {
        supplyClaims.put(forge, new PickupClaim(worker, expires));
    }

    WorkplaceSupplyWork.@Nullable Journey supplyJourney(UUID worker) {
        return supplyJourneys.get(worker);
    }

    void setSupplyJourney(UUID worker, WorkplaceSupplyWork.Journey journey) {
        supplyJourneys.put(worker, journey);
    }

    void cancelSupplyJourney(UUID worker) {
        var journey = supplyJourneys.remove(worker);
        if (journey != null) {
            supplyClaims.computeIfPresent(journey.forge, (id, claim) -> claim.hauler.equals(worker) ? null : claim);
            if (journey.pickup != null) {
                cancelPickup(journey.pickup, worker);
                journey.pickup = null;
            }
        }
    }

    @Nullable SupplyDestination supply(UUID worker) {
        var carried = cargo.get(worker);
        return carried == null ? null : carried.supply;
    }

    @Nullable UUID supplySource(UUID worker) {
        var carried = cargo.get(worker);
        return carried == null || carried.supply == null ? null : carried.workplace;
    }

    boolean collectSupplies(UUID worker, Facility warehouse, Facility forge, WorkplaceSupplyWork.Stock stock) {
        if (!workerCargo(worker).isEmpty() || supplying.containsKey(forge.id)) {
            return false;
        }
        var inventory = warehouse.inventory;
        int[] withdrawals = new int[inventory.getContainerSize()];
        var load = WorkerCargo.EMPTY;
        for (var stack : stock.contents()) {
            int remaining = stack.getCount();
            for (int slot = 0; slot < withdrawals.length && remaining > 0; slot++) {
                var available = inventory.getItem(slot);
                if (ItemStack.isSameItemSameComponents(stack, available)) {
                    int amount = Math.min(remaining, available.getCount() - withdrawals[slot]);
                    withdrawals[slot] += amount;
                    remaining -= amount;
                }
            }
            if (remaining != 0) return false;
            load = load.addComplete(stack, stack.getCount());
            if (load == null) return false;
        }
        if (load.isEmpty()) return false;
        for (int slot = 0; slot < withdrawals.length; slot++) {
            if (withdrawals[slot] > 0) inventory.removeItem(slot, withdrawals[slot]);
        }
        cargo.put(worker, new CarriedItem(worker, warehouse.id, load, false, false,
                new SupplyDestination(forge.id, false, false, stock.fuel().copyWithCount(1), stock.slots())));
        supplying.put(forge.id, worker);
        setDirty();
        return true;
    }

    void sendSuppliesBack(UUID worker) {
        var carried = cargo.get(worker);
        if (carried != null && carried.supply != null && !carried.supply.returning) {
            supplying.remove(carried.supply.forge, worker);
            cargo.put(worker, new CarriedItem(worker, carried.workplace, carried.contents, false, false,
                    new SupplyDestination(carried.supply.forge, carried.supply.fuel, true, carried.supply.fuelStack, carried.supply.slots)));
            setDirty();
        }
    }

    int unloadSupplies(UUID worker, java.util.function.UnaryOperator<ItemStack> insert) {
        var carried = cargo.get(worker);
        if (carried == null || carried.supply == null) {
            return 0;
        }
        var remaining = carried.contents.transfer(insert);
        int moved = carried.contents.count() - remaining.count();
        if (moved > 0) {
            if (remaining.isEmpty()) {
                cargo.remove(worker);
                supplying.remove(carried.supply.forge, worker);
            } else {
                cargo.put(worker, new CarriedItem(worker, carried.workplace, remaining, false, false, carried.supply));
            }
            setDirty();
        }
        return moved;
    }

    record SupplyDestination(UUID forge, boolean fuel, boolean returning, ItemStack fuelStack, List<WorkplaceSupplies.SlotSupply> slots) {
        private static final Codec<SupplyDestination> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("forge").forGetter(SupplyDestination::forge),
                Codec.BOOL.optionalFieldOf("fuel", false).forGetter(SupplyDestination::fuel),
                Codec.BOOL.optionalFieldOf("returning", false).forGetter(SupplyDestination::returning),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("fuel_stack", ItemStack.EMPTY).forGetter(SupplyDestination::fuelStack),
                WorkplaceSupplies.SlotSupply.CODEC.listOf(0, WorkerCargo.SLOTS).optionalFieldOf("slots", List.of()).forGetter(SupplyDestination::slots)
        ).apply(instance, SupplyDestination::new));

        int directSlot(ItemStack stack) {
            for (var slot : slots) {
                if (ItemStack.isSameItemSameComponents(slot.stack(), stack)) return slot.slot();
            }
            return -1;
        }

        boolean isFuel(ItemStack stack) {
            return fuel || ItemStack.isSameItemSameComponents(fuelStack, stack);
        }
    }

    public ItemStack cargo(UUID worker) {
        return workerCargo(worker).representative();
    }

    public List<ItemStack> cargoContents(UUID worker) {
        return workerCargo(worker).contents();
    }

    public int cargoCount(UUID worker) {
        return workerCargo(worker).count();
    }

    int visibleGrowth(ServerLevel level, Facility workplace) {
        UUID worker = workplace.worker;
        int maturity = WorkerCargo.DELIVERY_THRESHOLD - 2;
        int gathered = workplace.goodsCount();
        if (worker != null) {
            var carried = cargo.get(worker);
            if (carried != null && workplace.id.equals(carried.workplace) && !carried.delivering && carried.supply == null) {
                maturity = Math.max(1, deliveryThreshold(level, worker) - 2);
                gathered += carried.contents.count();
            }
        }
        // One visible crop grows across a delivery batch, even though individual work cycles finish sooner.
        return Math.min(GrowerWork.RIPE, (Math.min(gathered, maturity) * GrowerWork.RIPE + workplace.growth) / maturity);
    }

    WorkerCargo workerCargo(UUID worker) {
        var carried = cargo.get(worker);
        return carried == null ? WorkerCargo.EMPTY : carried.contents;
    }

    boolean deliveryPending(ServerLevel level, UUID worker) {
        var carried = cargo.get(worker);
        return carried != null && carried.supply == null && (carried.delivering || carried.contents.count() >= deliveryThreshold(level, worker));
    }

    static int deliveryThreshold(ServerLevel level, UUID worker) {
        return WorkerCargo.DELIVERY_THRESHOLD + GolemRecords.get(level).startingBonus(worker, GolemBonus.CARGO);
    }

    boolean hasManualCargo(UUID worker) {
        var contents = workerCargo(worker);
        return contents.earnedCount() < contents.count();
    }

    void dispatchCargo(UUID worker) {
        var carried = cargo.get(worker);
        if (carried != null && carried.supply == null && !carried.delivering) {
            cargo.put(worker, new CarriedItem(worker, carried.workplace, carried.contents, false, true));
            setDirty();
        }
    }

    public boolean produce(ServerLevel level, UUID worker, ItemStack output) {
        return produce(level, worker, output, output.getCount());
    }

    boolean produce(ServerLevel level, UUID worker, ItemStack output, int quantity) {
        var workplace = assignments.get(worker);
        if (workplace == null || !workplace.kind.produces() || output.isEmpty() || quantity <= 0
                || supply(worker) != null || deliveryPending(level, worker)) {
            return false;
        }
        var contents = workerCargo(worker).addComplete(output, quantity);
        if (contents == null) {
            return false;
        }
        recordProduction(level, worker, workplace, contents, output.getItem());
        return true;
    }

    public boolean storeGoods(ServerLevel level, UUID worker, Facility workplace, ItemStack output, int quantity) {
        return storeGoods(level, worker, workplace, List.of(output.copyWithCount(quantity)), output.getItem());
    }

    boolean storeGoods(ServerLevel level, UUID worker, Facility workplace, List<ItemStack> outputs, @Nullable Item focus) {
        if (assignments.get(worker) != workplace || !workplace.kind.produces() || supply(worker) != null) {
            return false;
        }
        var next = workplace.goods.add(outputs);
        if (next == null) {
            workplace.setGoodsBlocked(true);
            return false;
        }
        if (workplace.goods.count() == 0) {
            workplace.goodsSince = level.getGameTime();
        }
        workplace.setGoods(next);
        workplace.progress.recordProduction(MineCatalog.get(level.getServer()).upgrades(workplace.kind), focus);
        return true;
    }

    boolean canCollectGoods(Facility workplace, UUID worker, Facility warehouse, int capacity) {
        var load = workerCargo(worker);
        return workplace.goodsCount() > 0 && load.count() < capacity
                && workplace.goods.collect(load, capacity, forecastDeliveries(warehouse)).collected() != load;
    }

    boolean collectGoods(ServerLevel level, Facility workplace, UUID worker, Facility warehouse, int capacity) {
        var assignment = assignments.get(worker);
        if ((assignment != workplace && assignment != warehouse) || supply(worker) != null
                || !workplace.kind.produces() || warehouse.kind != FacilityKind.WAREHOUSE
                || !warehouse.settlement.equals(workplace.settlement) || !ProducerWork.available(level, workplace)
                || !ProducerWork.available(level, warehouse)) {
            return false;
        }
        var load = workerCargo(worker);
        var pickup = workplace.goods.collect(load, capacity, forecastDeliveries(warehouse));
        if (pickup.collected() == load) {
            return false;
        }
        cargo.put(worker, new CarriedItem(worker, assignment.id, pickup.collected(), false, true));
        workplace.setGoods(new GoodsBuffer(pickup.remaining().contents()));
        workplace.lastGoodsCollection = level.getGameTime();
        return true;
    }

    boolean hasGoodsCollector(ServerLevel level, Facility workplace, long now) {
        if (now < deferredPickups.getOrDefault(workplace.id, Long.MIN_VALUE)) {
            return false;
        }
        for (var warehouse : warehouses(workplace.settlement)) {
            if (!ProducerWork.available(level, warehouse)) continue;
            for (var id : warehouse.haulers.values()) {
                if (level.getEntity(id) instanceof MiniatureGolem hauler && hauler.isAlive()
                        && hauler.condition(level) > 0 && !RepairWork.inProgress(this, id)
                        && workplace.goods.canDeposit((WarehouseStock) warehouse.inventory)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void recordProduction(ServerLevel level, UUID worker, Facility workplace, WorkerCargo contents, @Nullable Item output) {
        cargo.put(worker, new CarriedItem(worker, workplace.id(), contents, false, false));
        workplace.progress.recordProduction(MineCatalog.get(level.getServer()).upgrades(workplace.kind), output);
        setDirty();
    }

    public boolean deposit(UUID worker, Facility warehouse) {
        return depositCargo(worker, warehouse) != Delivery.NONE;
    }

    ColonyTrade trade(UUID colony) {
        return trade.getOrDefault(colony, ColonyTrade.EMPTY);
    }

    void setTrade(UUID colony, ColonyTrade state) {
        trade.put(colony, state);
        setDirty();
    }

    boolean canStartExport(Facility warehouse, long now) {
        return now >= deferredExports.getOrDefault(warehouse.id, 0L);
    }

    void deferExport(Facility warehouse, long until) {
        deferredExports.put(warehouse.id, until);
    }

    boolean smallExportReady(Facility warehouse, long now) {
        return now - smallExports.computeIfAbsent(warehouse.id, ignored -> now) >= 600;
    }

    void resetSmallExportWait(Facility warehouse) {
        smallExports.remove(warehouse.id);
    }

    boolean exporting(UUID worker) {
        var carried = cargo.get(worker);
        return carried != null && carried.exporting();
    }

    boolean loadExport(ServerLevel level, UUID worker, Facility warehouse, int capacity) {
        if (assignments.get(worker) != warehouse || !workerCargo(worker).isEmpty() || !ProducerWork.available(level, warehouse)) {
            return false;
        }
        var plan = TradeWork.plan(level, this, warehouse, capacity);
        if (plan == null) return false;
        plan.slots().forEach((slot, count) -> warehouse.inventory.removeItem(slot, count));
        resetSmallExportWait(warehouse);
        cargo.put(worker, new CarriedItem(worker, warehouse.id, plan.cargo(), false, false, null, true));
        setDirty();
        return true;
    }

    boolean sellExport(ServerLevel level, UUID worker, Facility warehouse) {
        var carried = cargo.get(worker);
        if (assignments.get(worker) != warehouse || carried == null || !carried.exporting()) return false;
        var settings = trade(warehouse.settlement);
        long credits = TradeWork.quote(level, settings, carried.contents);
        if (credits <= 0 || credits > Long.MAX_VALUE - settings.credits()) return false;
        cargo.remove(worker);
        setTrade(warehouse.settlement, settings.earn(credits));
        return true;
    }

    void cancelExport(UUID worker) {
        var carried = cargo.get(worker);
        if (carried != null && carried.exporting()) {
            cargo.put(worker, new CarriedItem(worker, carried.workplace, carried.contents, false, false));
            setDirty();
        }
    }

    private Delivery depositCargo(UUID worker, Facility warehouse) {
        var carried = cargo.get(worker);
        if (warehouse.kind != FacilityKind.WAREHOUSE || carried == null || carried.supply != null || carried.exporting
                || !carried.contents.canDeposit(warehouse.inventory)) {
            return Delivery.NONE;
        }
        var remaining = carried.contents.transfer(warehouse.inventory::addItem);
        if (remaining.count() == carried.contents.count()) {
            return Delivery.NONE;
        }
        if (remaining.isEmpty()) {
            cargo.remove(worker);
        } else {
            cargo.put(worker, new CarriedItem(worker, carried.workplace, remaining, false, true));
        }
        setDirty();
        return remaining.earnedCount() < carried.contents.earnedCount() ? Delivery.EARNED : Delivery.MANUAL;
    }

    void editCargo(ServerLevel level, UUID worker, List<ItemStack> slots, int replacedSlot) {
        var carried = cargo.get(worker);
        var contents = workerCargo(worker).edit(slots, replacedSlot);
        if (contents.isEmpty()) {
            cargo.remove(worker);
        } else {
            var assignment = assignments.get(worker);
            UUID workplace = assignment == null ? carried == null ? null : carried.workplace : assignment.id;
            boolean dispatch = contents.earnedCount() < contents.count() || carried != null && carried.delivering;
            cargo.put(worker, new CarriedItem(worker, workplace, contents, false, dispatch));
        }
        long now = level.getGameTime();
        var producer = journeys.get(worker);
        if (producer != null) producer.cargoEdited(now);
        var hauler = hauling.get(worker);
        if (hauler != null) hauler.cargoEdited(now);
        setDirty();
    }

    void dropUnassignedCargo(ServerLevel level, MiniatureGolem worker) {
        var carried = cargo.get(worker.getUUID());
        if (carried != null && carried.workplace == null) {
            cargo.remove(worker.getUUID());
            carried.contents.contents().forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worker.blockPosition(), stack));
            setDirty();
        }
    }

    void retire(UUID worker) {
        cancelSupplyJourney(worker);
        var carried = cargo.get(worker);
        if (carried != null && carried.workplace != null) {
            cargo.remove(worker);
            if (carried.supply != null) {
                supplying.remove(carried.supply.forge, worker);
            }
            UUID recoveryId = UUID.randomUUID();
            recovery.put(recoveryId, new CarriedItem(recoveryId, carried.workplace, carried.contents, true, false));
            workplaceRevision++;
            setDirty();
        }
        var workplace = assignments.get(worker);
        if (workplace != null) {
            if (workplace.kind == FacilityKind.WAREHOUSE) {
                workplace.haulers.values().remove(worker);
                releaseWorker(worker);
            } else {
                release(workplace);
            }
        }
    }

    boolean hasRecovery(Facility workplace) {
        return recovery.values().stream().anyMatch(carried -> workplace.id.equals(carried.workplace));
    }

    void recover(Facility workplace, Inventory inventory) {
        var pickup = recovery.values().stream().filter(carried -> workplace.id.equals(carried.workplace)).findFirst();
        pickup.ifPresent(record -> {
            var remaining = record.contents.transfer(stack -> insertIntoPlayerInventory(inventory, stack));
            if (remaining.isEmpty()) {
                recovery.remove(record.worker);
            } else {
                recovery.put(record.worker, new CarriedItem(record.worker, record.workplace, remaining, true, false));
            }
            workplaceRevision++;
            setDirty();
        });
    }

    static ItemStack insertIntoPlayerInventory(Inventory inventory, ItemStack supplied) {
        var remaining = supplied.copy();
        while (!remaining.isEmpty()) {
            int slot = inventory.getSlotWithRemainingSpace(remaining);
            if (slot < 0) {
                slot = inventory.getFreeSlot();
            }
            if (slot < 0) {
                break;
            }
            int amount = Math.min(remaining.getCount(), remaining.getMaxStackSize() - inventory.getItem(slot).getCount());
            var transfer = remaining.copyWithCount(amount);
            inventory.add(slot, transfer);
            int moved = amount - transfer.getCount();
            if (moved == 0) {
                break;
            }
            remaining.shrink(moved);
        }
        return remaining;
    }

    private List<CarriedItem> savedCargo() {
        var saved = new ArrayList<>(cargo.values());
        saved.addAll(recovery.values());
        return saved;
    }

    public record Plot(Identifier dimension, BlockPos origin, Direction facing, boolean compact) {
        static final Codec<Plot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("dimension").forGetter(Plot::dimension),
                BlockPos.CODEC.fieldOf("origin").forGetter(Plot::origin),
                Direction.CODEC.fieldOf("facing").forGetter(Plot::facing),
                Codec.BOOL.optionalFieldOf("compact", false).forGetter(Plot::compact)
        ).apply(instance, Plot::new));
    }

    public final class Facility {
        private final UUID id;
        private final FacilityKind kind;
        private final UUID settlement;
        private final SimpleContainer inventory;
        private final @Nullable MineSettings mine;
        private final WorkplaceProgress progress;
        private @Nullable Plot plot;
        private @Nullable UUID worker;
        private final int number;
        private String customName;
        private final Map<Integer, UUID> haulers = new HashMap<>();
        private @Nullable HandoffLanes handoff;

        HandoffLanes handoff() {
            if (handoff == null) handoff = new HandoffLanes();
            return handoff;
        }
        private int nextOutput;
        private int growth;
        private int boostRemaining;
        private int forgeHeat;
        private boolean haulerSupplied;
        private ForgeWork.@Nullable Progress forgeProgress;
        private @Nullable Item pendingMixedOutput;
        private GoodsBuffer goods;
        private long goodsSince = Long.MIN_VALUE;
        private long lastGoodsCollection;
        private long goodsRevision;
        private boolean goodsBlocked;
        private long inventoryRevision;
        private long optionsRevision = -1;
        private int optionsLevel;
        private @Nullable MineCatalog optionsCatalog;
        private @Nullable HusbandryCatalog husbandryCatalog;
        private List<WorkplaceView.Output> options = List.of();

        private Facility(FacilitySnapshot snapshot, Map<Integer, Identifier> warehouseReservations) {
            id = snapshot.id;
            kind = snapshot.kind;
            settlement = snapshot.settlement;
            plot = snapshot.plot.orElse(null);
            worker = snapshot.worker.orElse(null);
            number = snapshot.number == 0 ? nextFacilityNumber(settlement, kind) : snapshot.number;
            if (snapshot.number == 0) {
                setDirty();
            }
            customName = snapshot.customName;
            goods = snapshot.stock.goods.isEmpty() ? GoodsBuffer.EMPTY : new GoodsBuffer(snapshot.stock.goods);
            var savedInventory = snapshot.stock.inventory;
            nextOutput = snapshot.nextOutput;
            growth = snapshot.growing.stage();
            boostRemaining = snapshot.growing.reserve();
            forgeHeat = snapshot.forge.heat();
            haulerSupplied = snapshot.forge.haulerSupplied();
            forgeProgress = snapshot.forge.progress().orElse(null);
            pendingMixedOutput = snapshot.pendingMixedOutput.flatMap(BuiltInRegistries.ITEM::getOptional).orElse(null);
            progress = new WorkplaceProgress(snapshot.progress, snapshot.legacyFocus, ColoniesData.this::setDirty);
            if (kind == FacilityKind.WAREHOUSE && plot != null) {
                for (var position : snapshot.haulers) {
                    if (position.slot < level() && !haulers.containsValue(position.worker)) {
                        haulers.putIfAbsent(position.slot, position.worker);
                    }
                }
            }
            mine = kind == FacilityKind.MINE ? new MineSettings() : null;
            if (kind == FacilityKind.REPAIR_STATION) {
                inventory = new RepairStock(savedInventory, this::level, this::stockChanged);
            } else {
                var contents = new ItemStack[kind.inventorySize];
                Arrays.fill(contents, ItemStack.EMPTY);
                for (int slot = 0; slot < Math.min(kind.inventorySize, savedInventory.size()); slot++) {
                    contents[slot] = savedInventory.get(slot);
                }
                // The playtest Forge stored its input before the fuel slot.
                if (kind == FacilityKind.FORGE && savedInventory.size() == 2) {
                    contents[ForgeCatalog.FUEL_SLOT] = savedInventory.get(1);
                    contents[ForgeCatalog.FIRST_INPUT] = savedInventory.get(0);
                    setDirty();
                }
                inventory = kind == FacilityKind.WAREHOUSE
                        ? new WarehouseStock(contents, lockedSlots(), warehouseReservations, this::stockChanged)
                        : new SimpleContainer(contents) {
                            @Override
                            public void setChanged() {
                                super.setChanged();
                                stockChanged();
                            }
                        };
            }
        }

        private void stockChanged() {
            inventoryRevision++;
            ColoniesData.this.setDirty();
        }

        public UUID id() { return id; }
        public FacilityKind kind() { return kind; }
        public UUID settlement() { return settlement; }
        public SimpleContainer inventory() { return inventory; }
        public int goodsCount() { return goods.count(); }
        public List<ItemStack> goodsContents() { return goods.contents(); }
        long goodsRevision() { return goodsRevision; }
        public boolean goodsBlocked() { return goodsBlocked || goods.count() >= GoodsBuffer.CAPACITY; }

        boolean takeGoods(Inventory inventory, int index) {
            var stack = goods.stack(index);
            if (stack.isEmpty()) return false;
            int accepted = stack.getCount() - insertIntoPlayerInventory(inventory, stack).getCount();
            if (accepted == 0) return false;
            setGoods(goods.remove(index, accepted));
            return true;
        }

        long pickupOrder(long now) {
            if (goods.count() == 0) {
                return now;
            }
            long waitingSince = Math.max(goodsSince, lastGoodsCollection);
            return waitingSince - (goodsBlocked() ? 300 : 0);
        }

        boolean goodsReady(long now, int minimum) {
            return goods.count() >= minimum || goods.count() > 0 && (goodsBlocked()
                    || goodsSince == Long.MIN_VALUE || now - goodsSince >= 300);
        }

        void setGoodsBlocked(boolean blocked) {
            if (blocked != goodsBlocked) {
                goodsBlocked = blocked;
                goodsRevision++;
            }
        }

        private void setGoods(GoodsBuffer next) {
            goods = next;
            goodsBlocked = false;
            goodsRevision++;
            ColoniesData.this.setDirty();
        }
        public @Nullable Plot plot() { return plot; }
        public @Nullable UUID worker() { return worker; }
        public String customName() { return customName; }

        public Component defaultName() {
            return number == 1 ? kind.displayName()
                    : Component.translatable("clockwork_colonies.facility.numbered_name", kind.displayName(), number);
        }

        public Component displayName() {
            return customName.isEmpty() ? defaultName() : Component.literal(customName);
        }

        public boolean hasDistinctName() {
            return number > 1 || !customName.isEmpty();
        }

        void setCustomName(String name) {
            if (!customName.equals(name)) {
                customName = name;
                setDirty();
            }
        }

        int lockedSlots() { return warehouseLocks.getOrDefault(id, 0); }

        public boolean warehouseSlotLocked(int slot) {
            return kind == FacilityKind.WAREHOUSE && slot >= 0 && slot < kind.inventorySize && (lockedSlots() & (1 << slot)) != 0;
        }

        Map<Integer, Identifier> warehouseReservations() {
            return inventory instanceof WarehouseStock stock ? stock.reservations() : Map.of();
        }

        void setWarehouseSlotLocked(int slot, boolean locked) {
            if (!(inventory instanceof WarehouseStock stock)) return;
            int before = lockedSlots();
            int bit = 1 << slot;
            int after = locked ? before | bit : before & ~bit;
            if (before == after) return;
            if (after == 0) warehouseLocks.remove(id);
            else warehouseLocks.put(id, after);
            stock.reserve(slot, locked);
            setDirty();
        }

        public @Nullable UUID hauler(int slot) { return haulers.get(slot); }
        boolean hasAssignedHauler() { return !haulers.isEmpty(); }
        public int growth() { return growth; }
        long inventoryRevision() { return inventoryRevision; }
        int forgeHeat() { return forgeHeat; }
        ForgeWork.@Nullable Progress forgeProgress() { return forgeProgress; }

        void setForgeProgress(ForgeWork.@Nullable Progress progress) {
            forgeProgress = progress;
            setDirty();
        }

        public boolean canSmelt(ServerLevel level) {
            return kind == FacilityKind.FORGE && ForgeWork.plan(level, this) != null;
        }

        void setForgeHeat(int heat) {
            forgeHeat = heat;
            stockChanged();
        }

        public int level() { return progress.level(); }
        public long experience() { return progress.experience(); }
        WorkplaceProgress progress() { return progress; }

        public List<MineCatalog.Material> mineMaterials(MineCatalog catalog) {
            return java.util.Objects.requireNonNull(mine, "Expected a Mine")
                    .available(catalog, inventory, inventoryRevision, level());
        }

        public List<Item> focuses() {
            return progress.focuses();
        }

        List<WorkplaceView.Output> options(MineCatalog catalog) {
            return options(catalog, null);
        }

        private List<WorkplaceView.Output> options(MineCatalog catalog, @Nullable HusbandryCatalog animals) {
            if (optionsCatalog != catalog || husbandryCatalog != animals || optionsRevision != inventoryRevision || optionsLevel != level()) {
                options = switch (kind) {
                    case MINE, QUARRY -> MinerWork.options(this, catalog);
                    case FARM, LUMBERYARD -> GrowerWork.options(this, catalog);
                    case HUSBANDRY -> animals == null ? List.of() : HusbandryWork.outputs(animals, this);
                    default -> List.of();
                };
                progress.retainFocuses(options.stream().filter(WorkplaceView.Output::usable).map(WorkplaceView.Output::item).toList());
                optionsCatalog = catalog;
                husbandryCatalog = animals;
                optionsRevision = inventoryRevision;
                optionsLevel = level();
            }
            return options;
        }

        public List<WorkplaceView.Output> outputs(ServerLevel level) {
            return kind == FacilityKind.FORGE ? ForgeWork.outputs(level, this) :
                    options(MineCatalog.get(level.getServer()), kind == FacilityKind.HUSBANDRY ? HusbandryCatalog.at(level) : null);
        }

        public int boostRemaining() { return boostRemaining; }

        void setBoostRemaining(int ticks) {
            boostRemaining = ticks;
            setDirty();
        }

        void setGrowth(int growth) {
            this.growth = growth;
            setDirty();
        }

        public int nextOutput() {
            return nextOutput;
        }

        public void setNextOutput(int index) {
            nextOutput = index;
            setDirty();
        }

        @Nullable Item pendingMixedOutput() {
            return pendingMixedOutput;
        }

        void setPendingMixedOutput(@Nullable Item item) {
            if (item != pendingMixedOutput) {
                pendingMixedOutput = item;
                setDirty();
            }
        }

        private FacilitySnapshot snapshot() {
            var contents = new ArrayList<ItemStack>(inventory.getContainerSize());
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                contents.add(inventory.getItem(slot).copy());
            }
            if (inventory instanceof RepairStock stock) {
                stock.appendOverflow(contents);
            }
            return new FacilitySnapshot(id, kind, settlement, Optional.ofNullable(plot), Optional.ofNullable(worker),
                    new FacilityStock(contents, goods.contents()), nextOutput, new ProductionBoost.GrowingState(growth, boostRemaining), progress.snapshot(), Optional.empty(),
                    Optional.ofNullable(pendingMixedOutput).map(BuiltInRegistries.ITEM::getKey),
                    haulers.entrySet().stream().sorted(Map.Entry.comparingByKey())
                            .map(entry -> new HaulerPosition(entry.getKey(), entry.getValue())).toList(), customName, number,
                    new ForgeWork.State(forgeHeat, Optional.ofNullable(forgeProgress), haulerSupplied));
        }
    }

    private record FacilityStock(List<ItemStack> inventory, List<ItemStack> goods) {
        private static final FacilityStock EMPTY = new FacilityStock(List.of(), List.of());
        private static final com.mojang.serialization.MapCodec<FacilityStock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ItemStack.OPTIONAL_CODEC.listOf().fieldOf("inventory").forGetter(FacilityStock::inventory),
                ItemStack.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(FacilityStock::goods)
        ).apply(instance, FacilityStock::new));
    }

    private record FacilitySnapshot(UUID id, FacilityKind kind, UUID settlement, Optional<Plot> plot,
                                    Optional<UUID> worker, FacilityStock stock, int nextOutput, ProductionBoost.GrowingState growing,
                                    WorkplaceProgress.State progress, Optional<Identifier> legacyFocus,
                                    Optional<Identifier> pendingMixedOutput, List<HaulerPosition> haulers, String customName, int number,
                                    ForgeWork.State forge) {
        private static final Codec<FacilitySnapshot> CODEC = RecordCodecBuilder.<FacilitySnapshot>create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(FacilitySnapshot::id),
                StringRepresentable.fromEnum(FacilityKind::values).fieldOf("kind").forGetter(FacilitySnapshot::kind),
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(FacilitySnapshot::settlement),
                Plot.CODEC.optionalFieldOf("plot").forGetter(FacilitySnapshot::plot),
                UUIDUtil.CODEC.optionalFieldOf("worker").forGetter(FacilitySnapshot::worker),
                FacilityStock.CODEC.forGetter(FacilitySnapshot::stock),
                Codec.INT.optionalFieldOf("next_output", 0).forGetter(FacilitySnapshot::nextOutput),
                ProductionBoost.GrowingState.CODEC.forGetter(FacilitySnapshot::growing),
                WorkplaceProgress.State.CODEC.optionalFieldOf("progress").forGetter(saved -> Optional.of(saved.progress())),
                WorkplaceProgress.State.CODEC.optionalFieldOf("mine").forGetter(saved -> Optional.empty()),
                Identifier.CODEC.optionalFieldOf("focus").forGetter(FacilitySnapshot::legacyFocus),
                Identifier.CODEC.optionalFieldOf("pending_mixed_output").forGetter(FacilitySnapshot::pendingMixedOutput),
                HaulerPosition.CODEC.listOf().optionalFieldOf("haulers", List.of()).forGetter(FacilitySnapshot::haulers),
                Codec.STRING.optionalFieldOf("custom_name", "").forGetter(FacilitySnapshot::customName),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("number", 0).forGetter(FacilitySnapshot::number),
                ForgeWork.State.CODEC.forGetter(FacilitySnapshot::forge)
        ).apply(instance, (id, kind, settlement, plot, worker, stock, nextOutput, growth, progress, oldMine, legacyFocus, pendingMixedOutput, haulers, customName, number, forge) ->
                new FacilitySnapshot(id, kind, settlement, plot, worker, stock, nextOutput, growth,
                        progress.or(() -> oldMine).orElse(WorkplaceProgress.State.INITIAL), legacyFocus, pendingMixedOutput, haulers, customName, number, forge)));
    }

    private record HaulerPosition(int slot, UUID worker) {
        private static final Codec<HaulerPosition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, 2).fieldOf("slot").forGetter(HaulerPosition::slot),
                UUIDUtil.CODEC.fieldOf("worker").forGetter(HaulerPosition::worker)
        ).apply(instance, HaulerPosition::new));
    }

    private record CarriedItem(UUID worker, @Nullable UUID workplace, WorkerCargo contents, boolean retired, boolean delivering,
                               @Nullable SupplyDestination supply, boolean exporting) {
        private CarriedItem(UUID worker, @Nullable UUID workplace, WorkerCargo contents, boolean retired, boolean delivering,
                            @Nullable SupplyDestination supply) {
            this(worker, workplace, contents, retired, delivering, supply, false);
        }

        private CarriedItem(UUID worker, @Nullable UUID workplace, WorkerCargo contents, boolean retired, boolean delivering) {
            this(worker, workplace, contents, retired, delivering, null);
        }

        private static final Codec<CarriedItem> CODEC = RecordCodecBuilder.<CarriedItem>create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("worker").forGetter(CarriedItem::worker),
                UUIDUtil.CODEC.optionalFieldOf("mine").forGetter(carried -> Optional.ofNullable(carried.workplace)),
                WorkerCargo.CODEC.optionalFieldOf("contents").forGetter(record -> Optional.of(record.contents)),
                ItemStack.CODEC.optionalFieldOf("stack").forGetter(record -> Optional.empty()),
                Codec.BOOL.optionalFieldOf("retired", false).forGetter(CarriedItem::retired),
                Codec.BOOL.optionalFieldOf("delivering", false).forGetter(CarriedItem::delivering),
                SupplyDestination.CODEC.optionalFieldOf("forge_supply").forGetter(carried -> Optional.ofNullable(carried.supply)),
                Codec.BOOL.optionalFieldOf("exporting", false).forGetter(CarriedItem::exporting)
        ).apply(instance, (worker, workplace, contents, legacy, retired, delivering, supply, exporting) -> new CarriedItem(worker, workplace.orElse(null),
                contents.orElseGet(() -> legacy.map(WorkerCargo::legacy).orElse(WorkerCargo.EMPTY)), retired,
                delivering || legacy.isPresent(), supply.orElse(null), exporting)));
    }
}
