package net.sprocketgames.clockwork.test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.RepairStationMenu;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import static net.sprocketgames.clockwork.test.MineGameTests.useKit;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class PhaseFiveGameTests {
    private static final BlockPos QUARRY = new BlockPos(5, 1, 4);
    private static final BlockPos REPAIR = new BlockPos(5, 1, 4);
    private static final BlockPos SECOND_WORKER = new BlockPos(7, 1, 8);

    private PhaseFiveGameTests() {}

    static void warehouseProgression(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var data = fixture.data;
        var player = fixture.player;
        var warehouse = fixture.warehouse;
        var miner = recruit(test, player, STATUE);
        var hauler = recruit(test, player, SECOND_WORKER);
        var second = recruit(test, player, new BlockPos(7, 1, 6));
        var third = recruit(test, player, new BlockPos(8, 1, 6));
        test.assertTrue(data.assign(fixture.mine, miner.getUUID()), "A producer gets the remaining colony worker");
        var menu = fixture.warehouseMenu();
        warehouse.inventory().setItem(26, new ItemStack(Items.WHEAT, 3));
        menu.broadcastChanges();
        test.assertValueEqual(menu.view().haulers().size(), 1, "Only one Level 1 position is unlocked");
        test.assertValueEqual(menu.view().progress().experience(), 0L, "Manual warehouse changes do not award XP");
        test.assertFalse(change(menu, player, 1, second.getUUID()), "Level 1 rejects a second position");
        test.assertFalse(change(menu, player, 0, miner.getUUID()), "A golem cannot take two jobs");
        int oldRevision = menu.view().revision();
        test.assertTrue(change(menu, player, 0, hauler.getUUID()), "The first hauler can be assigned");
        test.assertFalse(menu.change(player, oldRevision, 0, Optional.empty()), "A stale release cannot clear a new assignment");
        var kitTwo = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get());
        test.assertFalse(useKit(test, player, WAREHOUSE, kitTwo), "A Warehouse cannot upgrade before enough deliveries");
        test.assertValueEqual(kitTwo.getCount(), 1, "An early kit is preserved");

        miner.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        deliverLots(test, fixture, miner, 101);
        test.assertValueEqual(warehouse.experience(), 100L, "One XP per internal delivery, capped at 100");
        test.assertValueEqual(warehouse.inventory().countItem(Items.COAL), 202, "Two items per trip do not double XP");
        test.assertTrue(useKit(test, player, WAREHOUSE, kitTwo), "The right kit upgrades a ready Warehouse");
        menu.broadcastChanges();
        test.assertValueEqual(menu.view().haulers().size(), 2, "Level 2 unlocks the second position");
        test.assertValueEqual(warehouse.hauler(0), hauler.getUUID(), "Upgrade preserves the first assignment");
        test.assertTrue(change(menu, player, 1, second.getUUID()), "Level 2 admits the second hauler");
        test.assertFalse(change(menu, player, 2, third.getUUID()), "Level 2 rejects a third position");
        deliverLots(test, fixture, miner, 300);
        test.assertTrue(useKit(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get())),
                "A second kit completes Warehouse progression");
        test.assertBlockProperty(WAREHOUSE, FacilityBlock.APPEARANCE, 3);
        menu.broadcastChanges();
        test.assertTrue(change(menu, player, 2, third.getUUID()), "Level 3 admits the third hauler");
        test.assertFalse(change(menu, player, 3, miner.getUUID()), "There is no fourth position");
        test.assertTrue(change(menu, player, 1, null), "Release a single position");
        test.assertTrue(warehouse.hauler(1) == null && data.assignment(second.getUUID()) == null, "Only the selected hauler is released");
        test.assertValueEqual(warehouse.hauler(2), third.getUUID(), "Releasing slot 2 leaves slot 3 in place");
        test.assertValueEqual(warehouse.experience(), 0L, "The maximum level stops earning Warehouse XP");
        test.assertValueEqual(hauler.professionExperience(level, ClockworkColonies.id("hauling")), 0, "Warehouse XP never levels an idle hauler");
        test.assertValueEqual(warehouse.inventory().getContainerSize(), 27, "Warehouse capacity never changes");

        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var saved = ColoniesData.get(disk);
            var restored = saved.facility(warehouse.id());
            test.assertValueEqual(restored.level(), 3, "Warehouse level survives reload");
            test.assertValueEqual(restored.hauler(0), hauler.getUUID(), "First Warehouse assignment survives");
            test.assertValueEqual(restored.hauler(2), third.getUUID(), "The third position survives the vacancy");
            test.assertTrue(saved.assignment(third.getUUID()) == restored, "The shared assignment index is rebuilt");
            test.assertValueEqual(restored.inventory().countItem(Items.COAL), 802, "Warehouse contents survive");
        }
        test.succeed();
    }

    private static void deliverLots(GameTestHelper test, Fixture fixture, MiniatureGolem producer, int trips) {
        for (int trip = 0; trip < trips; trip++) {
            test.assertTrue(fixture.data.produce(test.getLevel(), producer.getUUID(), new ItemStack(Items.COAL, 2)), "Queue a fixture delivery");
            test.assertTrue(fixture.data.deliver(test.getLevel(), producer.getUUID(), fixture.warehouse), "Complete the internal delivery");
        }
    }

    static void haulingAndRelease(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var miner = recruit(test, fixture.player, STATUE);
        var hauler = recruit(test, fixture.player, SECOND_WORKER);
        var workEntrance = ProducerWork.entrance(fixture.mine);
        miner.snapTo(Vec3.atBottomCenterOf(workEntrance));
        hauler.snapTo(Vec3.atBottomCenterOf(workEntrance).add(0.3, 0, 0));
        fixture.mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(fixture.data.assign(fixture.mine, miner.getUUID()), "Assign the producer");
        test.assertTrue(fixture.data.produce(level, miner.getUUID(), new ItemStack(Items.COAL, 9)), "The producer has a mixed load");
        test.assertTrue(fixture.data.produce(level, miner.getUUID(), new ItemStack(Items.RAW_COPPER, 2)), "Second cargo type");
        var menu = fixture.warehouseMenu();
        test.assertTrue(change(menu, fixture.player, 0, hauler.getUUID()), "Recruit the hauler");
        var skill = ClockworkColonies.id("hauling");
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 11, "The hauler physically picks up both stacks"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.data.cargoCount(miner.getUUID()), 0, "Pickup transfers the producer's actual cargo");
                    test.assertTrue(fixture.warehouse.inventory().isEmpty(), "Collected cargo must travel to reach storage");
                    test.assertTrue(change(menu, fixture.player, 0, null), "Release the hauler while carrying");
                    test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 11, "Release retains the cargo");
                })
                .thenExecuteAfter(25, () -> {
                    test.assertTrue(fixture.warehouse.inventory().isEmpty(), "A released worker cannot deliver magically");
                    test.assertTrue(change(menu, fixture.player, 0, hauler.getUUID()), "Reassignment resumes the interrupted delivery");
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COAL), 9,
                        "The hauler reaches the Warehouse. Position " + hauler.position().subtract(Vec3.atLowerCornerOf(test.absolutePos(MINE)))
                                + ", route " + hauler.getNavigation().getTargetPos() + ", state " + hauler.diagnostic(level)))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 2, "Both types reach storage");
                    test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 0, "The deposit removed the carried batch");
                    test.assertValueEqual(fixture.warehouse.experience(), 1L, "One Warehouse XP for the completed delivery");
                    test.assertValueEqual(hauler.professionExperience(level, skill), 1, "The hauler receives one personal XP");
                    test.assertValueEqual(miner.professionExperience(level, skill), 0, "The producer's skills are independent");
                    test.assertValueEqual(ProfessionSkill.level(0), 1, "Hauling starts at Level 1");
                    test.assertValueEqual(ProfessionSkill.level(100), 2, "Hauling shares the Level 2 threshold");
                    test.assertValueEqual(ProfessionSkill.level(300), 3, "Hauling shares the Level 3 threshold");
                })
                .thenSucceed();
    }

    static void concurrentGoods(GameTestHelper test, boolean playerFirst) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var player = fixture.player;
        var mine = fixture.mine;
        var data = fixture.data;
        var warehouse = fixture.warehouse;
        var producer = recruit(test, player, STATUE);
        var hauler = recruit(test, player, SECOND_WORKER);
        test.assertTrue(data.assign(mine, producer.getUUID()), "Staff the Mine");
        test.assertTrue(change(fixture.warehouseMenu(), player, 0, hauler.getUUID()), "Assign a Warehouse hauler");
        test.assertTrue(data.storeGoods(level, producer.getUUID(), mine, new ItemStack(Items.COAL), 6), "Store six coal");
        test.assertTrue(data.storeGoods(level, producer.getUUID(), mine, new ItemStack(Items.RAW_COPPER), 12), "Store twelve copper");

        var warehouseInventory = warehouse.inventory();
        for (int slot = 0; slot < warehouseInventory.getContainerSize(); slot++) {
            warehouseInventory.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        warehouseInventory.setItem(0, new ItemStack(Items.COAL, 58));
        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        for (int slot = 0; slot < 36; slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        player.getInventory().setItem(0, new ItemStack(Items.COAL, 62));
        player.getInventory().setItem(1, new ItemStack(Items.RAW_COPPER, 60));

        // Execute the two server operations in the same tick, with the player using its original menu view.
        long revision = menu.goods().revision();
        if (playerFirst) {
            test.assertTrue(menu.takeGoods(player, revision, 0), "The player takes the two coal that fit");
        }
        try {
            var collect = ColoniesData.class.getDeclaredMethod("collectGoods", net.minecraft.server.level.ServerLevel.class,
                    ColoniesData.Facility.class, UUID.class, ColoniesData.Facility.class, int.class);
            collect.setAccessible(true);
            test.assertTrue((boolean) collect.invoke(data, level, mine, hauler.getUUID(), warehouse, 12),
                    "The hauler takes the coal still available");
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
        test.assertFalse(menu.takeGoods(player, revision, 0), "The old view cannot take copper from the former coal slot");
        menu.broadcastChanges();
        test.assertTrue(menu.takeGoods(player, menu.goods().revision(), 0), "The fresh view allows taking four copper");
        test.assertValueEqual(player.getInventory().countItem(Items.RAW_COPPER), 64, "The player takes only the copper that fits");
        test.assertFalse(menu.takeGoods(player, menu.goods().revision(), 0), "With the inventory full, nothing more moves");
        int playerCoal = player.getInventory().countItem(Items.COAL) - 62;
        int haulerCoal = data.cargoCount(hauler.getUUID());
        test.assertValueEqual(playerCoal, playerFirst ? 2 : 0, "The first operation sees only its available stock");
        test.assertValueEqual(haulerCoal + playerCoal, 6, "The player and hauler account for all six coal");
        test.assertValueEqual(data.cargo(hauler.getUUID()).getItem(), Items.COAL, "Copper stays out of the full Warehouse");
        test.assertValueEqual(mine.goodsCount(), 8, "All copper rejected by the full player inventory remains in Goods");
        hauler.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        test.assertTrue(data.deliver(level, hauler.getUUID(), warehouse), "The hauler delivers the exact collected amount");
        test.assertFalse(data.deliver(level, hauler.getUUID(), warehouse), "Replaying the deposit cannot deliver anything else");
        test.assertValueEqual(warehouseInventory.countItem(Items.COAL) + playerCoal, 64, "The final transfer conserves coal");
        test.succeed();
    }

    static void concurrentPartialPickup(GameTestHelper test) throws ReflectiveOperationException {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var data = fixture.data;
        var player = fixture.player;
        var warehouse = fixture.warehouse;
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = facility(test, QUARRY);
        var miner = recruit(test, player, STATUE, MechanicalTrait.SMOOTH_GEARS);
        var quarrier = recruit(test, player, new BlockPos(8, 1, 5), MechanicalTrait.SMOOTH_GEARS);
        var first = recruit(test, player, SECOND_WORKER);
        var second = recruit(test, player, new BlockPos(7, 1, 6));
        test.assertTrue(data.assign(fixture.mine, miner.getUUID()), "Staff the Mine");
        test.assertTrue(data.assign(quarry, quarrier.getUUID()), "Staff the Quarry");
        miner.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        deliverLots(test, fixture, miner, 100);
        standAt(test, player, WAREHOUSE);
        test.assertTrue(useKit(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get())),
                "Upgrade the Warehouse for two haulers");
        var menu = fixture.warehouseMenu();
        test.assertTrue(change(menu, player, 0, first.getUUID()) && change(menu, player, 1, second.getUUID()),
                "Assign both haulers");
        var inventory = warehouse.inventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) inventory.setItem(slot, new ItemStack(Items.STONE, 64));
        inventory.setItem(0, new ItemStack(Items.COAL, 58));
        inventory.setItem(26, new ItemStack(Items.RAW_COPPER));
        test.assertTrue(menu.clickMenuButton(player, WarehouseMenu.lockButton(26, true)), "Reserve the last slot for copper");
        inventory.removeItem(26, 1);
        test.assertTrue(data.produce(level, miner.getUUID(), new ItemStack(Items.COAL, 12)), "Queue the first load");
        test.assertTrue(data.produce(level, quarrier.getUUID(), new ItemStack(Items.COAL, 12)), "Queue a competing load");
        var collect = ColoniesData.class.getDeclaredMethod("collect", net.minecraft.server.level.ServerLevel.class,
                UUID.class, UUID.class, ColoniesData.Facility.class, int.class);
        collect.setAccessible(true);
        test.assertTrue((boolean) collect.invoke(data, level, miner.getUUID(), first.getUUID(), warehouse, 12),
                "The first hauler collects what fits");
        test.assertValueEqual(data.cargoCount(first.getUUID()), 6, "The trip takes only the six items that fit");
        test.assertValueEqual(data.cargoCount(miner.getUUID()), 6, "The producer retains the rest");
        test.assertFalse((boolean) collect.invoke(data, level, quarrier.getUUID(), second.getUUID(), warehouse, 12),
                "The second hauler cannot collect against the same room");
        test.assertValueEqual(data.cargoCount(quarrier.getUUID()), 12, "The competing load is preserved");
        test.assertTrue(inventory.getItem(26).isEmpty(), "The empty copper reservation stays available for copper");
        test.assertValueEqual(inventory.countItem(Items.COAL), 58, "In-flight cargo does not mutate Warehouse stock");
        first.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        miner.setNoAi(true);
        quarrier.setNoAi(true);
        var alternate = new java.util.concurrent.atomic.AtomicReference<ColoniesData.Facility>();
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(inventory.countItem(Items.COAL), 64, "The carrier deposits the exact fit"))
                .thenExecute(() -> {
                    test.assertValueEqual(data.cargoCount(first.getUUID()), 0, "The deposit clears the carrier");
                    var alternatePos = new BlockPos(12, 1, 3);
                    place(test, player, alternatePos, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
                    alternate.set(facility(test, alternatePos));
                    inventory.setItem(0, new ItemStack(Items.COAL, 62));
                    try {
                        test.assertTrue((boolean) collect.invoke(data, level, quarrier.getUUID(), second.getUUID(), warehouse, 12),
                                "The second hauler collects when space opens");
                    } catch (ReflectiveOperationException error) {
                        throw new IllegalStateException(error);
                    }
                    inventory.setItem(0, new ItemStack(Items.COAL, 64));
                })
                .thenWaitUntil(() -> test.assertValueEqual(alternate.get().inventory().countItem(Items.COAL), 2,
                        "The hauler delivers to another Warehouse if the first fills in transit"))
                .thenExecute(() -> test.assertValueEqual(data.cargoCount(second.getUUID()), 0, "The alternate drop-off clears the same two items"))
                .thenSucceed();
    }

    static void repairStationLevels(GameTestHelper test) {
        var fixture = new Fixture(test);
        var player = fixture.player;
        place(test, player, REPAIR, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        var station = facility(test, REPAIR);
        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        var grease = ColoniesContent.LUBRICANT.get();
        var level = test.getLevel();
        var worker = recruit(test, player, STATUE);
        test.assertTrue(fixture.data.assign(fixture.mine, worker.getUUID()), "Assign the worker that will use the Repair Station");
        standAt(test, player, REPAIR);
        var sequence = test.startSequence();
        var thresholds = List.of(5, 15, 0);
        for (int stage = 1; stage <= 3; stage++) {
            int stationLevel = stage;
            int required = thresholds.get(stage - 1);
            int capacity = 16 << (stage - 1);
            var kit = stage == 1 ? ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get()
                    : ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get();
            sequence.thenExecute(() -> {
                test.assertValueEqual(station.level(), stationLevel, "The same station gains a level");
                for (var item : List.of(gear, grease)) {
                    int before = station.inventory().countItem(item);
                    var supplies = new ItemStack(item, 64);
                    use(test, player, REPAIR, supplies);
                    test.assertValueEqual(station.inventory().countItem(item), capacity, "Stock stops at the current level capacity");
                    test.assertValueEqual(supplies.getCount(), 64 - (capacity - before), "The player keeps everything that did not fit");
                }
                use(test, player, REPAIR, ItemStack.EMPTY);
                var menu = (RepairStationMenu) player.containerMenu;
                menu.broadcastChanges();
                test.assertValueEqual(menu.progress().level(), stationLevel, "The menu shows the current station level");
                test.assertValueEqual(menu.progress().experience(), 0L, "The stage starts with an empty XP bar");
                test.assertValueEqual(menu.progress().nextThreshold(), required, "The menu uses the Repair Station XP threshold");
                for (int slot = 0; slot < RepairStationMenu.SUPPLY_SLOTS; slot++) {
                    test.assertValueEqual(menu.capacity(slot), capacity, "The menu reports the correct capacity for each supply");
                }
            });
            for (int visit = 1; visit <= required; visit++) {
                long expected = visit;
                sequence.thenExecuteAfter(45, () -> {
                            test.assertValueEqual(station.experience(), expected - 1, "XP advances only on completed visits");
                            worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
                            worker.setMaintenance(level, 15, 15);
                        })
                        .thenWaitUntil(() -> test.assertTrue(worker.condition(level) == 100 && worker.lubrication(level) == 100,
                                "Level " + stationLevel + " station completes combined visit " + expected))
                        .thenExecute(() -> test.assertValueEqual(station.experience(), expected, "Both supplies in one visit award one point"));
                if (visit == required - 1) {
                    sequence.thenExecute(() -> {
                        var earlyKit = new ItemStack(kit);
                        test.assertFalse(useKit(test, player, REPAIR, earlyKit), "The station cannot upgrade one XP early");
                        test.assertFalse(earlyKit.isEmpty(), "A refused upgrade keeps the kit");
                    });
                }
            }
            if (required > 0) {
                sequence.thenExecute(() -> {
                    var menu = (RepairStationMenu) player.containerMenu;
                    menu.broadcastChanges();
                    test.assertTrue(menu.progress().isReady(), "The meter fills when enough services finish");
                    if (stationLevel == 1) {
                        var server = level.getServer();
                        server.getDataStorage().saveAndJoin();
                        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                                DataFixers.getDataFixer(), level.registryAccess())) {
                            test.assertValueEqual(ColoniesData.get(disk).facility(station.id()).experience(), 5L,
                                    "Completed service XP survives a save and reload");
                        }
                    }
                    var readyKit = new ItemStack(kit);
                    test.assertTrue(useKit(test, player, REPAIR, readyKit), "The matching kit upgrades the ready station");
                    test.assertTrue(readyKit.isEmpty(), "The successful upgrade consumes one kit");
                    test.assertBlockProperty(REPAIR, FacilityBlock.APPEARANCE, stationLevel + 1);
                });
            }
        }
        sequence.thenSucceed();
    }

    static void repairs(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var player = fixture.player;
        var capture = level.getStructureManager().get(ClockworkColonies.id("repair_station/level_1")).orElseThrow();
        test.assertValueEqual(capture.getSize(), new Vec3i(8, 5, 6), "The station capture uses the actual build bounds");
        test.assertValueEqual(capture.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.POLISHED_TUFF).size(),
                48, "The captured tuff floor survives");
        place(test, player, REPAIR, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        var station = facility(test, REPAIR);
        var worker = recruit(test, player, STATUE);
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
        test.assertTrue(fixture.data.assign(fixture.mine, worker.getUUID()), "Assign the miner");
        standAt(test, player, REPAIR);
        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        use(test, player, REPAIR, new ItemStack(gear, 15));
        var gearStack = new ItemStack(gear, 2);
        use(test, player, REPAIR, gearStack);
        test.assertValueEqual(gearStack.getCount(), 1, "Held-item stocking leaves excess gears in hand");
        test.assertValueEqual(station.inventory().getItem(0).getCount(), 16, "Held-item stocking tops up the gear slot");
        test.assertTrue(station.inventory().getItem(1).isEmpty(), "Gears cannot fill the grease slot");
        use(test, player, REPAIR, ItemStack.EMPTY);
        var menu = (RepairStationMenu) player.containerMenu;
        int firstPlayerSlot = RepairStationMenu.SUPPLY_SLOTS;
        player.getInventory().setItem(9, new ItemStack(Items.COAL));
        menu.clicked(firstPlayerSlot, 0, ContainerInput.QUICK_MOVE, player);
        test.assertTrue(player.getInventory().getItem(9).is(Items.COAL), "Unrelated items cannot be stocked");
        var lubricant = ColoniesContent.LUBRICANT.get();
        test.assertValueEqual(firstPlayerSlot, 2, "The station has exactly two supply slots");
        test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(lubricant)), "The gear slot rejects grease");
        test.assertFalse(menu.getSlot(1).mayPlace(new ItemStack(gear)), "The grease slot rejects gears");
        player.getInventory().setItem(9, new ItemStack(lubricant, 64));
        menu.clicked(firstPlayerSlot, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(player.getInventory().getItem(9).getCount(), 48, "Shift-click leaves excess lubricant in inventory");
        test.assertValueEqual(station.inventory().countItem(lubricant), 16, "Shift-click fills the grease slot to its level cap");
        menu.clicked(1, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(station.inventory().countItem(lubricant), 0, "Shift-click retrieves lubricant");
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, player);
        use(test, player, REPAIR, new ItemStack(gear, 2));
        var stockedMenu = (RepairStationMenu) player.containerMenu;
        worker.setMaintenance(level, 16, 16);
        var serviceStarted = new long[1];
        test.startSequence()
                .thenExecuteAfter(70, () -> {
                    test.assertValueEqual(worker.condition(level), 16, "Gears stay stocked above 15%");
                    test.assertValueEqual(worker.lubrication(level), 16, "Grease service starts at 15%");
                    worker.setMaintenance(level, 15, 0);
                })
                .thenWaitUntil(() -> {
                    var marker = (net.sprocketgames.clockwork.colonies.FacilityMarker) level.getBlockEntity(station.plot().origin());
                    test.assertTrue(marker.active(), "The Repair Station lights up during service");
                    test.assertValueEqual(worker.blockPosition(), station.plot().origin(), "The worker enters the Repair Station");
                    serviceStarted[0] = test.getTick();
                })
                .thenExecuteAfter(295, () -> {
                    test.assertValueEqual(worker.condition(level), 15, "Service cannot finish early");
                    test.assertValueEqual(station.inventory().countItem(gear), 2, "Service only uses parts when it completes");
                    test.assertValueEqual(station.experience(), 0L, "An unfinished visit earns no station XP");
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.condition(level), 100, "A worker repairs itself from 15%"))
                .thenExecute(() -> {
                    test.assertValueEqual(test.getTick() - serviceStarted[0], 300L, "Repair takes 15 seconds after entering");
                    test.assertValueEqual(station.inventory().countItem(gear), 1, "Repairs use one Gear Assembly");
                    test.assertValueEqual(worker.lubrication(level), 0, "A Gear Assembly does not lubricate the golem");
                    worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
                    fixture.mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
                })
                .thenExecuteAfter(150, () -> test.assertValueEqual(worker.professionExperience(level, ClockworkColonies.id("mine")),
                        0, "A dry miner cannot finish a cycle at its usual speed"))
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, ClockworkColonies.id("mine")),
                        1, "A dry miner still works"))
                .thenExecute(() -> {
                    stockedMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player);
                    use(test, player, REPAIR, new ItemStack(lubricant, 2));
                    test.assertValueEqual(station.inventory().countItem(gear), 0, "The station has no gears");
                    test.assertTrue(fixture.data.produce(level, worker.getUUID(), new ItemStack(Items.GOLD_INGOT, 2)), "Carry a load through maintenance");
                    worker.setMaintenance(level, 14, 15);
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.lubrication(level), 100, "Grease services lubrication at 15%"))
                .thenExecute(() -> {
                    test.assertValueEqual(worker.condition(level), 14, "Lubricant does not replace worn gears");
                    test.assertValueEqual(station.inventory().countItem(lubricant), 1, "One lubricant is used");
                    int gold = fixture.data.cargoContents(worker.getUUID()).stream().filter(stack -> stack.is(Items.GOLD_INGOT))
                            .mapToInt(ItemStack::getCount).sum();
                    test.assertValueEqual(gold, 2, "Repair travel retains the original cargo");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.GOLD_INGOT), 0, "Service does not duplicate cargo to storage");
                    use(test, player, REPAIR, new ItemStack(gear));
                    worker.setMaintenance(level, 15, 15);
                })
                .thenWaitUntil(() -> test.assertTrue(worker.condition(level) == 100 && worker.lubrication(level) == 100,
                        "One visit services both kinds of maintenance"))
                .thenExecute(() -> {
                    test.assertTrue(station.inventory().isEmpty(), "Combined service consumes one of each supply");
                    worker.setCondition(level, 0);
                    use(test, player, REPAIR, new ItemStack(gear));
                    fixture.mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
                })
                .thenExecuteAfter(70, () -> {
                    test.assertValueEqual(worker.condition(level), 0, "Zero condition requires manual repair even with a stocked station");
                    test.assertValueEqual(station.inventory().countItem(gear), 1, "A broken worker did not use the station");
                    player.snapTo(worker.position().add(0, 0, -1));
                    var replacement = new ItemStack(gear);
                    player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
                    var priorScreen = player.containerMenu;
                    test.assertTrue(worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction(),
                            "Owner can repair the stopped worker");
                    test.assertValueEqual(worker.condition(level), 100, "Manual repair restores full condition");
                    test.assertTrue(replacement.isEmpty(), "Manual repair consumes one gear");
                    test.assertValueEqual(station.experience(), 3L, "Only completed station visits award XP");
                    test.assertTrue(player.containerMenu == priorScreen, "Manual servicing never opens the profile");
                    test.assertValueEqual(player.statusMessage.getStyle().getColor().getValue(), 0xffad78, "Status text is copper");
                    test.assertTrue(player.statusMessage.getStyle().isBold(), "Status text uses a bold style");
                    var extraGears = new ItemStack(gear);
                    player.setItemInHand(InteractionHand.MAIN_HAND, extraGears);
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    test.assertValueEqual(extraGears.getCount(), 1, "Healthy gears are not replaced");
                    test.assertTrue(player.containerMenu == priorScreen, "Unused gears do not open the profile");
                    worker.setMaintenance(level, 80, 40);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(lubricant));
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    test.assertValueEqual(worker.condition(level), 80, "Manual grease leaves the gears alone");
                    test.assertValueEqual(worker.lubrication(level), 100, "Manual grease restores lubrication");
                    var extraGrease = new ItemStack(lubricant);
                    player.setItemInHand(InteractionHand.MAIN_HAND, extraGrease);
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    test.assertValueEqual(extraGrease.getCount(), 1, "Full lubrication keeps the grease");
                    test.assertTrue(player.containerMenu == priorScreen, "Manual grease never opens the profile");
                    var wax = new ItemStack(Items.HONEYCOMB, 2);
                    player.setItemInHand(InteractionHand.MAIN_HAND, wax);
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    test.assertValueEqual(wax.getCount(), 1, "Vanilla waxing only consumes one honeycomb");
                    test.assertTrue(player.containerMenu == priorScreen, "Honeycomb never opens the profile");
                    var waxMessage = (TranslatableContents) player.statusMessage.getContents();
                    test.assertValueEqual(waxMessage.getKey(), "clockwork_core.golem.already_waxed", "Already waxed gives feedback");
                    worker.setWeatherState(WeatherState.EXPOSED);
                    var axe = new ItemStack(Items.IRON_AXE);
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    player.setItemInHand(InteractionHand.OFF_HAND, axe);
                    test.assertValueEqual(worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO),
                            InteractionResult.PASS, "Empty main hand defers to the offhand axe");
                    test.assertTrue(worker.interact(player, InteractionHand.OFF_HAND, Vec3.ZERO).consumesAction(), "The axe removes wax first");
                    test.assertValueEqual(worker.getWeatherState(), WeatherState.EXPOSED, "Removing wax leaves the patina");
                    test.assertValueEqual(((TranslatableContents) player.statusMessage.getContents()).getKey(),
                            "clockwork_core.golem.wax_removed", "Unwaxing gives feedback");
                    worker.interact(player, InteractionHand.OFF_HAND, Vec3.ZERO);
                    test.assertValueEqual(worker.getWeatherState(), WeatherState.UNAFFECTED, "Scraping removes one oxidation stage");
                    test.assertValueEqual(((TranslatableContents) player.statusMessage.getContents()).getKey(),
                            "clockwork_core.golem.patina_scraped", "Scraping gives feedback");
                    test.assertTrue(worker.interact(player, InteractionHand.OFF_HAND, Vec3.ZERO).consumesAction(), "The clean axe click is handled");
                    test.assertValueEqual(((TranslatableContents) player.statusMessage.getContents()).getKey(),
                            "clockwork_core.golem.nothing_to_scrape", "A clean golem still gives feedback");
                    test.assertValueEqual(axe.getDamageValue(), 2, "Only successful axe uses cause durability loss");
                    test.assertTrue(player.containerMenu == priorScreen, "Axe clicks never open the profile");
                    var mining = ClockworkColonies.id("mine");
                    for (int i = 0; i < 300; i++) {
                        worker.gainExperience(level, mining);
                    }
                    player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    var skills = ((DetailsMenu) player.containerMenu).skills();
                    var production = (TranslatableContents) skills.stream().filter(skill -> skill.id().equals(mining))
                            .findFirst().orElseThrow().benefit().orElseThrow().getContents();
                    test.assertValueEqual(production.getKey(), "clockwork_core.golem.skill_bonus_yield", "Mining has a skill benefit tooltip");
                    test.assertValueEqual(production.getArgs()[0], 3, "Level 3 mining gives an extra item every third cycle");
                    var hauling = (TranslatableContents) skills.stream().filter(skill -> skill.id().equals(ClockworkColonies.id("hauling")))
                            .findFirst().orElseThrow().benefit().orElseThrow().getContents();
                    test.assertValueEqual(hauling.getArgs()[0], 12, "Level 1 hauling exposes its actual cargo limit");
                    test.assertValueEqual(MaintenanceSettings.smokeInterval(16), 0, "No mechanical smoke at 16%");
                    test.assertValueEqual(MaintenanceSettings.smokeInterval(15), 20, "Smoke starts at 15%");
                    test.assertValueEqual(MaintenanceSettings.smokeInterval(5), 5, "Smoke quickens at 5%");
                    test.assertValueEqual(MaintenanceSettings.smokeInterval(0), 1, "A stopped golem smokes continuously");
                }).thenSucceed();
    }

    static void maintenanceClocks(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var worker = recruit(test, fixture.player, STATUE, MechanicalTrait.NIMBLE_MECHANISMS);
        worker.recordActiveWork(level, 1199);
        test.assertValueEqual(worker.condition(level), 100, "Condition waits for a full 60 seconds");
        worker.recordActiveWork(level, 1);
        test.assertValueEqual(worker.condition(level), 99, "Condition loses one point at 60 seconds");
        test.assertValueEqual(worker.lubrication(level), 100, "Lubrication is unchanged at 60 seconds");
        worker.recordActiveWork(level, 599);
        test.assertValueEqual(worker.lubrication(level), 100, "Lubrication waits for 90 seconds");
        worker.recordActiveWork(level, 1);
        test.assertValueEqual(worker.lubrication(level), 99, "Lubrication loses one point at 90 seconds");
        test.assertValueEqual(worker.condition(level), 99, "Condition and lubrication have different timers");
        test.assertValueEqual(MaintenanceSettings.speedMultiplier(100), 1.0, "Full grease is full speed");
        for (int[] point : new int[][] {{0, 50}, {5, 60}, {10, 70}, {15, 80}, {25, 90}, {50, 100}, {75, 100}}) {
            int speed = (int) Math.round(100 * MaintenanceSettings.speedMultiplier(point[0]));
            test.assertValueEqual(speed, point[1], "Speed at " + point[0] + "% lubrication");
        }
        for (int lubrication = 1; lubrication <= 100; lubrication++) {
            test.assertTrue(MaintenanceSettings.speedMultiplier(lubrication) >= MaintenanceSettings.speedMultiplier(lubrication - 1),
                    "More grease should always maintain or increase speed");
        }
        worker.setMaintenance(level, 100, 100);
        worker.recordActiveWork(level, 1199);
        test.assertTrue(fixture.data.assign(fixture.mine, worker.getUUID()), "Assign the miner");
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.startSequence().thenExecuteAfter(110, () -> {
            test.assertValueEqual(worker.condition(level), 100, "An empty Mine does not cause wear");
            test.assertValueEqual(worker.lubrication(level), 100, "Waiting does not consume grease");
            fixture.mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        }).thenWaitUntil(() -> test.assertValueEqual(worker.condition(level), 99, "Active work completes the next wear point"))
                .thenExecute(() -> {
                    test.assertValueEqual(worker.lubrication(level), 100, "Other meter retains its own progress");
                    worker.setMaintenance(level, 100, 99);
                    worker.recordActiveWork(level, 1199);
                    worker.saveWithoutId(saved);
                    worker.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                }).thenExecuteAfter(90, () -> {
                    var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
                    restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
                    test.assertTrue(restored.getUUID().equals(worker.getUUID()), "Reload the same golem");
                    test.assertValueEqual(restored.condition(level), 100, "Unloaded entity ticks cause no wear");
                    test.assertValueEqual(restored.lubrication(level), 99, "Unloaded entity ticks consume no grease");
                    test.assertTrue(level.addFreshEntity(restored), "Reattach the worker after simulated chunk unload");
                    restored.recordActiveWork(level, 1);
                    test.assertValueEqual(restored.condition(level), 99, "Saved partial progress resumes on the next active tick");
                })
                .thenSucceed();
    }

    static void repairQueue(GameTestHelper test) {
        var fixture = new Fixture(test);
        var player = fixture.player;
        var level = test.getLevel();
        var quarry = new BlockPos(9, 1, 4);
        var farm = new BlockPos(5, 1, 10);
        var repairSite = new BlockPos(11, 1, 7);
        place(test, player, repairSite, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        place(test, player, quarry, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        place(test, player, farm, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var station = facility(test, repairSite);
        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        station.inventory().setItem(0, new ItemStack(gear, 3));
        var first = recruit(test, player, STATUE);
        var second = recruit(test, player, SECOND_WORKER);
        var third = recruit(test, player, new BlockPos(7, 1, 7));
        test.assertTrue(fixture.data.assign(fixture.mine, first.getUUID())
                && fixture.data.assign(facility(test, quarry), second.getUUID())
                && fixture.data.assign(facility(test, farm), third.getUUID()), "Assign three workers");
        var entrance = Vec3.atBottomCenterOf(ProducerWork.entrance(station));
        first.snapTo(entrance.add(0.12, 0, 0.12));
        first.setCondition(level, 15);
        var firstExited = new boolean[1];
        test.onEachTick(() -> {
            if (first.condition(level) == 100 && first.getZ() < station.plot().origin().getZ()) {
                firstExited[0] = true;
            }
        });

        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(first.getState() != CopperGolemState.IDLE, "The first worker starts service");
        }).thenExecute(() -> {
            second.snapTo(entrance.add(-0.25, 0, 0));
            second.setCondition(level, 15);
        }).thenExecuteAfter(30, () -> {
            third.snapTo(entrance.add(0, 0, -0.22));
            third.setCondition(level, 15);
        }).thenExecuteAfter(40, () -> {
            test.assertValueEqual(second.getState(), CopperGolemState.IDLE, "The second worker waits");
            test.assertValueEqual(third.getState(), CopperGolemState.IDLE, "The third worker waits");
            test.assertTrue(second.getZ() < station.plot().origin().getZ() && third.getZ() < second.getZ(),
                    "Golems line up outside in arrival order");
            test.assertValueEqual(station.inventory().countItem(gear), 3, "Queued work has yet to use a part");
        }).thenWaitUntil(() -> {
            test.assertTrue(firstExited[0] && second.getState() != CopperGolemState.IDLE,
                    "The second worker enters after the first has stepped out");
            test.assertValueEqual(third.getState(), CopperGolemState.IDLE, "The third worker does not jump the queue");
        }).thenWaitUntil(() -> {
            test.assertTrue(second.condition(level) == 100 && third.getState() != CopperGolemState.IDLE,
                    "The last worker takes its turn when the second finishes");
        }).thenWaitUntil(() -> {
            test.assertValueEqual(third.condition(level), 100, "The final queued worker finishes service");
            test.assertValueEqual(station.inventory().countItem(gear), 0, "Each worker uses exactly one gear");
            test.assertTrue(first.distanceToSqr(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine))) <= 0.64,
                    "After service the first worker returns to its workplace");
        }).thenSucceed();
    }

    static void golemRenaming(GameTestHelper test) {
        var fixture = new Fixture(test);
        var player = fixture.player;
        var level = test.getLevel();
        var worker = recruit(test, player, STATUE);
        player.snapTo(worker.position().add(0, 0, -1));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        var profile = (DetailsMenu) player.containerMenu;
        test.assertTrue(profile.canRenameGolem(), "The colony owner can edit the golem name");
        test.assertValueEqual(worker.statusKey(), "admitted", "Jade distinguishes an admitted colony worker");
        test.assertFalse(profile.renameGolem(player, "x".repeat(51)), "Reject overlong names on the server");
        test.assertTrue(profile.renameGolem(player, "  Penny Spring  "), "The open profile renames its golem");
        var name = Component.literal("Penny Spring");
        test.assertValueEqual(worker.getCustomName(), name, "The name is trimmed and saved on the entity");

        var visitor = new MenuPlayer(level, "ClockworkVisitor");
        visitor.snapTo(player.position());
        worker.interact(visitor, InteractionHand.MAIN_HAND, Vec3.ZERO);
        var visitorProfile = (DetailsMenu) visitor.containerMenu;
        test.assertFalse(visitorProfile.canRenameGolem(), "Visitors have a read-only profile");
        test.assertFalse(visitorProfile.renameGolem(visitor, "Visitor's name"), "The server rejects edits by visitors");

        var tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("Tag Name"));
        player.setItemInHand(InteractionHand.MAIN_HAND, tag);
        worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        test.assertValueEqual(tag.getCount(), 1, "Name Tags stay in hand");
        test.assertValueEqual(worker.getCustomName(), name, "Name Tags cannot rename a miniature golem");
        test.assertTrue(profile.renameGolem(player, ""), "An empty edit restores the default name");
        test.assertTrue(worker.getCustomName() == null, "Restoring the default clears the custom name");
        test.assertTrue(profile.renameGolem(player, "Penny Spring"), "Rename again through the same screen");

        var warehouse = fixture.warehouseMenu();
        test.assertFalse(profile.renameGolem(player, "Stale edit"), "A closed profile cannot rename a golem");
        test.assertTrue(warehouse.view().candidates().stream().anyMatch(candidate -> candidate.id().equals(worker.getUUID())
                && candidate.name().getString().equals("Penny Spring")), "Warehouse options show the custom name");
        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var mine = (WorkplaceMenu) player.containerMenu;
        mine.broadcastChanges();
        test.assertTrue(mine.view().candidates().stream().anyMatch(candidate -> candidate.id().equals(worker.getUUID())
                && candidate.name().getString().equals("Penny Spring")), "Workplace options show the custom name");
        test.succeed();
    }

    static void workplaceRenaming(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var player = fixture.player;
        var worker = recruit(test, player, STATUE);
        test.assertTrue(fixture.data.assign(fixture.mine, worker.getUUID()), "Assign a golem to the Mine");
        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var mine = (WorkplaceMenu) player.containerMenu;
        var visitor = new MenuPlayer(level, "ClockworkVisitor");
        standAt(test, visitor, MINE);
        test.assertFalse(mine.rename(visitor, "Visitor's Mine"), "Visitors cannot rename the Mine");
        test.assertFalse(mine.rename(player, "x".repeat(51)), "Overlong names are rejected");
        test.assertTrue(mine.rename(player, "  Copper Cut  "), "The open workplace can be renamed");
        test.assertValueEqual(mine.facilityName().value(), "Copper Cut", "The active menu sees the trimmed name");
        test.assertValueEqual(worker.workplace(level).orElseThrow().name(), Component.literal("Copper Cut"),
                "The golem's assigned location uses the custom name");
        player.snapTo(worker.position().add(0, 0, -1));
        worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        var profile = (DetailsMenu) player.containerMenu;
        test.assertValueEqual(profile.lines().get(1), Component.translatable("clockwork_core.golem.workplace", Component.literal("Copper Cut")),
                "The golem's profile shows the new workplace name");
        test.assertFalse(mine.rename(player, "Stale edit"), "A closed workplace menu cannot rename a facility");

        var warehouse = fixture.warehouseMenu();
        test.assertTrue(warehouse.rename(player, "Stores"), "The Warehouse can be renamed");
        test.assertTrue(warehouse.rename(player, " "), "Clearing the name restores the default");
        test.assertValueEqual(warehouse.facilityName().value(), "", "The custom Warehouse name is cleared");
        place(test, player, REPAIR, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        standAt(test, player, REPAIR);
        use(test, player, REPAIR, ItemStack.EMPTY);
        var repair = (RepairStationMenu) player.containerMenu;
        test.assertTrue(repair.rename(player, "Gear Bench"), "The Repair Station can be renamed");

        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var beforePacking = (WorkplaceMenu) player.containerMenu;
        var original = test.absolutePos(MINE);
        test.assertTrue(player.gameMode.destroyBlock(original), "Pack the renamed Mine");
        test.assertFalse(beforePacking.rename(player, "Packed edit"), "The obsolete plot cannot be renamed");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(original).inflate(2),
                drop -> drop.getItem().is(ColoniesContent.MINE_ITEM.get()));
        test.assertValueEqual(drops.size(), 1, "Packing drops one Mine item");
        var packed = drops.getFirst().getItem();
        test.assertValueEqual(packed.getHoverName().getString(), "Copper Cut", "The packed item shows the facility name");
        var relocated = MINE.north(2);
        place(test, player, relocated, packed.copy());
        test.assertValueEqual(facility(test, relocated).customName(), "Copper Cut", "Relocating preserves the name");
        test.assertValueEqual(facility(test, relocated).defaultName(), fixture.mine.kind().displayName(),
                "Moving the first Mine keeps its original default name");

        standAt(test, player, MINE);
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var secondMine = facility(test, MINE);
        var numberedName = Component.translatable("clockwork_colonies.facility.numbered_name", secondMine.kind().displayName(), 2);
        test.assertValueEqual(secondMine.displayName(), numberedName, "The next Mine uses a numbered default");
        use(test, player, MINE, ItemStack.EMPTY);
        var secondMenu = (WorkplaceMenu) player.containerMenu;
        test.assertTrue(secondMenu.rename(player, "New Shaft"), "The numbered Mine can be customised");
        test.assertTrue(secondMenu.rename(player, ""), "Clearing a numbered Mine restores its own default");
        test.assertValueEqual(secondMine.displayName(), numberedName, "The numbered name returns");

        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var saved = ColoniesData.get(disk);
            test.assertValueEqual(saved.facility(fixture.mine.id()).customName(), "Copper Cut",
                    "The Mine's custom name survives reload");
            test.assertValueEqual(saved.facility(secondMine.id()).displayName(), numberedName, "The number survives reload");
        }
        test.succeed();
    }

    static void skilledHaulerCapacity(GameTestHelper test) {
        haulerCapacity(test, MechanicalTrait.SMOOTH_GEARS, 100, 20, 24);
    }

    static void reinforcedHaulerCapacity(GameTestHelper test) {
        haulerCapacity(test, MechanicalTrait.REINFORCED_CHASSIS, 0, 16, 16);
    }

    private static void haulerCapacity(GameTestHelper test, MechanicalTrait trait, int experience, int expected, int capacity) {
        var fixture = new Fixture(test);
        var player = fixture.player;
        var level = test.getLevel();
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = facility(test, QUARRY);
        var miner = recruit(test, player, STATUE);
        var quarrier = recruit(test, player, SECOND_WORKER);
        var hauler = recruit(test, player, new BlockPos(7, 1, 3), trait);
        miner.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
        quarrier.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));
        hauler.snapTo(miner.position().add(0.3, 0, 0));
        // Isolate the seeded batches so new production cannot change the first delivery's contents.
        test.assertTrue(fixture.data.assign(fixture.mine, miner.getUUID()), "Assign the Mine");
        test.assertTrue(fixture.data.assign(quarry, quarrier.getUUID()), "Assign the Quarry");
        test.assertTrue(fixture.data.storeGoods(level, miner.getUUID(), fixture.mine, new ItemStack(Items.COAL), 10),
                "The Mine has ten ready items");
        test.assertTrue(fixture.data.storeGoods(level, quarrier.getUUID(), quarry, new ItemStack(Items.GRANITE), 10),
                "The Quarry has ten ready items");
        var hauling = ClockworkColonies.id("hauling");
        for (int trip = 0; trip < experience; trip++) {
            hauler.gainExperience(level, hauling);
        }
        test.assertTrue(change(fixture.warehouseMenu(), player, 0, hauler.getUUID()), "Assign the hauler");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargoCount(hauler.getUUID()) >= expected,
                        "The hauler holds more than the ordinary Level 1 limit of twelve"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.warehouse.inventory().isEmpty(), "Both loads fit into one trip");
                    test.assertTrue(fixture.data.cargoCount(hauler.getUUID()) <= capacity, "The hauler respects its capacity");
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.warehouse.inventory().countItem(Items.GRANITE)
                                + fixture.warehouse.inventory().countItem(Items.COAL) >= expected,
                        "The collected cargo arrives in the Warehouse. Position " + hauler.position().subtract(Vec3.atLowerCornerOf(fixture.warehouse.plot().origin()))
                                + ", cargo " + fixture.data.cargoContents(hauler.getUUID())
                                + ", stored " + fixture.warehouse.inventory().getItems().stream().filter(stack -> !stack.isEmpty()).toList()
                                + ", state " + hauler.diagnostic(level)))
                .thenSucceed();
    }

    static void townHallStability(GameTestHelper test) {
        var fixture = new Fixture(test);
        var player = fixture.player;
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = facility(test, QUARRY);
        var miner = recruit(test, player, STATUE);
        var second = recruit(test, player, SECOND_WORKER);
        var forgePos = new BlockPos(8, 1, 6);
        place(test, player, forgePos, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var third = recruit(test, player, forgePos.south());
        test.assertTrue(fixture.data.assign(fixture.mine, miner.getUUID()), "Staff the Mine");
        test.assertTrue(fixture.data.assign(quarry, second.getUUID()), "Staff the Quarry");
        var level = test.getLevel();
        var initial = ColonyAdvancementGameTests.hallChecks(test, player, HALL);
        test.assertValueEqual(initial.checklist().size(), 4, "Level 2 shows all four requirements");
        test.assertValueEqual(initial.checklistState().checked(), 2, "Only the Warehouse is checked with two ordinary workers");
        test.assertTrue(fixture.data.assign(facility(test, forgePos), third.getUUID()), "Staff the third producer");
        ColonyAdvancementGameTests.upgradeWorkplace(test, player, MINE, miner, fixture.warehouse, 2);
        var skilled = ColonyAdvancementGameTests.hallChecks(test, player, HALL);
        test.assertValueEqual(skilled.checklistState().checked(), 7, "The trained golem requirement is independently unchecked");
        ColonyAdvancementGameTests.train(level, miner, ClockworkColonies.id("mine"), 2);
        var view = ColonyAdvancementGameTests.hallChecks(test, player, HALL);
        test.assertValueEqual(view.checklistState().checked(), 15, "All requirements qualify before the timer advances");
        var townHalls = TownHallData.get(level);
        var settlement = townHalls.at(level, test.absolutePos(HALL));
        var savedTicks = new AtomicInteger();
        var savedWorker = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.startSequence().thenExecuteAfter(60, () -> {
            TownHallAdvancement.recheck(level, settlement.id());
            view.broadcastChanges();
            test.assertTrue(view.checklistState().seconds() > 0, "The continuous timer advances");
            second.snapTo(Vec3.atBottomCenterOf(test.absolutePos(WAREHOUSE.north())));
            TownHallAdvancement.recheck(level, settlement.id());
            view.broadcastChanges();
            test.assertTrue(view.checklistState().met(0) && view.checklistState().seconds() > 0,
                    "A worker away from its workplace still counts as staffed");
            var kit = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get());
            useKit(test, player, HALL, kit);
            test.assertValueEqual(TownHallData.get(test.getLevel()).at(test.getLevel(), test.absolutePos(HALL)).level(), 1,
                    "An early Town Hall upgrade is rejected");
            test.assertValueEqual(kit.getCount(), 1, "An early Town Hall upgrade keeps the kit");
            test.assertBlockPresent(Blocks.AIR, HALL.above());
            savedTicks.set(townHalls.stabilityTicks(settlement.id()));
            var server = level.getServer();
            server.getDataStorage().saveAndJoin();
            try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                    DataFixers.getDataFixer(), level.registryAccess())) {
                test.assertValueEqual(TownHallData.get(disk).stabilityTicks(settlement.id()), savedTicks.get(),
                        "Qualified stability is restored exactly from the saved world");
            }
            second.saveWithoutId(savedWorker);
            second.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            TownHallAdvancement.recheck(level, settlement.id());
            view.broadcastChanges();
            test.assertTrue(view.checklistState().paused(), "A temporarily unloaded worker pauses stability");
        }).thenExecuteAfter(45, () -> {
            test.assertValueEqual(townHalls.stabilityTicks(settlement.id()), savedTicks.get(), "Unloaded time adds no progress");
            var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
            restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), savedWorker.buildResult()));
            test.assertTrue(level.addFreshEntity(restored), "Reload the missing producer");
            TownHallAdvancement.recheck(level, settlement.id());
            view.broadcastChanges();
            test.assertFalse(view.checklistState().paused(), "Stability resumes as the worker loads");
            test.assertValueEqual(townHalls.stabilityTicks(settlement.id()), savedTicks.get(), "Resuming retains the previous ticks");
        }).thenExecuteAfter(25, () -> {
            test.assertTrue(townHalls.stabilityTicks(settlement.id()) > savedTicks.get(), "The loaded workers earn stability again");
            standAt(test, player, QUARRY);
            action(test, player, quarry, QUARRY, "release", null);
            standAt(test, player, HALL);
            use(test, player, HALL, ItemStack.EMPTY);
            var updated = (DetailsMenu) player.containerMenu;
            test.assertFalse(updated.checklistState().met(0), "The lost condition visibly unticks");
            test.assertValueEqual(updated.checklistState().seconds(), 0, "The whole continuous timer resets");
        }).thenSucceed();
    }

    private static boolean change(WarehouseMenu menu, MenuPlayer player, int position, UUID worker) {
        menu.broadcastChanges();
        return menu.change(player, menu.view().revision(), position, Optional.ofNullable(worker));
    }

    static ColoniesData.Facility facility(GameTestHelper test, BlockPos pos) {
        return FacilityBlock.find(test.getLevel(), test.absolutePos(pos), test.getBlockState(pos));
    }

    private static void standAt(GameTestHelper test, MenuPlayer player, BlockPos pos) {
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(pos.north())));
    }

    private static final class Fixture {
        private final GameTestHelper test;
        private final MenuPlayer player;
        private final ColoniesData data;
        private final ColoniesData.Facility mine;
        private final ColoniesData.Facility warehouse;

        Fixture(GameTestHelper test) {
            this.test = test;
            player = new MenuPlayer(test.getLevel(), "ClockworkPhaseFive");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
            place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
            place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
            mine = facility(test, MINE);
            warehouse = facility(test, WAREHOUSE);
            data = ColoniesData.get(test.getLevel());
        }

        WarehouseMenu warehouseMenu() {
            standAt(test, player, WAREHOUSE);
            use(test, player, WAREHOUSE, ItemStack.EMPTY);
            var menu = (WarehouseMenu) player.containerMenu;
            menu.broadcastChanges();
            return menu;
        }
    }
}
