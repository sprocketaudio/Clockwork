package net.sprocketgames.clockwork.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.datafix.DataFixers;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.WorkplaceToolWear;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class BatchDeliveryGameTests {
    private static final BlockPos HALL = new BlockPos(1, 1, 1);
    private static final BlockPos MINE = new BlockPos(7, 1, 4);
    private static final BlockPos STATUE = new BlockPos(6, 1, 3);
    private static final BlockPos WAREHOUSE = new BlockPos(10, 1, 9);

    private BatchDeliveryGameTests() {
    }

    static void thresholdAndPartialDeposit(GameTestHelper test) {
        var setup = new MineFixture(test);
        var level = test.getLevel();
        var worker = setup.worker;
        var id = worker.getUUID();
        var mining = ClockworkColonies.id("mine");
        for (int practice = 0; practice < 104; practice++) {
            worker.gainExperience(level, mining);
        }
        setup.mine.inventory().setItem(1, new ItemStack(Items.TNT, 2));
        setup.fillWarehouse();
        setup.warehouse.inventory().setItem(0, new ItemStack(Items.COAL, 63));

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(setup.mine.goodsCount(), 2, "The first skill bonus fits in Goods"))
                .thenExecute(() -> {
                    test.assertValueEqual(setup.mine.goodsContents().size(), 1, "The two coal share one stack");
                    test.assertValueEqual(setup.warehouse.inventory().countItem(Items.COAL), 63, "Below threshold the worker stays at the Mine");
                    test.assertValueEqual(worker.professionExperience(level, mining), 105, "Two items award one Mining XP");
                    test.assertValueEqual(setup.mine.experience(), 1L, "Two items award one Mine XP");
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(setup.mine.inventory().getItem(0)), 4,
                            "A multi-item harvest advances wear by one cycle");
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(setup.data.cargoCount(id), 1, "The worker takes the item that fits the Warehouse");
                    test.assertValueEqual(setup.mine.goodsCount(), 11, "The remaining goods stay in the Mine");
                })
                .thenExecute(() -> {
                    test.assertValueEqual(setup.mine.inventory().getItem(0).getDamageValue(), 2, "Ten completed cycles wear the tool twice");
                    test.assertTrue(setup.mine.inventory().getItem(1).getCount() == 1 && setup.mine.boostRemaining() == 700, "Ten 50-tick cycles use 500 ticks from one TNT");
                    test.assertValueEqual(setup.mine.experience(), 10L, "The Mine earns ten XP across twelve items");
                    test.assertValueEqual(worker.professionExperience(level, mining), 114, "The worker earns ten Mining XP");
                })
                .thenWaitUntil(() -> test.assertValueEqual(setup.warehouse.inventory().countItem(Items.COAL), 64, "Warehouse accepts one item"))
                .thenExecute(() -> {
                    test.assertValueEqual(setup.data.cargoCount(id), 0, "The carried item was deposited");
                    test.assertValueEqual(setup.mine.goodsCount(), 11, "The first deposit leaves the other eleven goods at the Mine");
                    test.assertValueEqual(setup.mine.boostRemaining(), 700, "Delivery pauses the reserve");
                    test.assertValueEqual(setup.mine.experience(), 10L, "Depositing grants no Mine XP");
                    test.assertValueEqual(worker.professionExperience(level, mining), 114, "Depositing grants no Mining XP");
                })
                .thenWaitUntil(() -> test.assertTrue(setup.mine.goodsCount() >= 12, "The Mine can work while awaiting Warehouse space"))
                .thenExecute(() -> setup.warehouse.inventory().setItem(1, ItemStack.EMPTY))
                .thenWaitUntil(() -> test.assertValueEqual(setup.warehouse.inventory().countItem(Items.COAL), 76,
                        "The worker delivers a full batch once the Warehouse has room"))
                .thenExecute(() -> test.assertFalse(setup.data.deposit(id, setup.warehouse), "A second transfer cannot duplicate a completed deposit"))
                .thenSucceed();
    }

    static void capacityAndMixedSave(GameTestHelper test) {
        var setup = new MineFixture(test);
        var level = test.getLevel();
        var id = setup.worker.getUUID();
        var mining = ClockworkColonies.id("mine");
        var supplies = List.of(Items.APPLE, Items.SAND, Items.DIRT, Items.IRON_PICKAXE);
        for (Item item : supplies) {
            test.assertTrue(setup.data.produce(level, id, new ItemStack(item)), "Each distinct item takes a cargo slot");
        }
        test.assertTrue(setup.data.produce(level, id, new ItemStack(Items.APPLE, 2)), "Identical stacks merge");
        test.assertFalse(setup.data.produce(level, id, new ItemStack(Items.IRON_PICKAXE)), "An unstackable item needs a new slot");
        test.assertFalse(setup.data.produce(level, id, new ItemStack(Items.APPLE, 14)), "A batch cannot partly enter a slot with space for thirteen");
        test.assertValueEqual(setup.data.cargoContents(id).stream().map(ItemStack::getCount).toList(), List.of(3, 1, 1, 1),
                "Rejected results leave all original quantities intact");
        setup.fillWarehouse();
        setup.mine.inventory().setItem(1, new ItemStack(Items.TNT, 2));

        test.startSequence().thenExecuteAfter(125, () -> {
            test.assertValueEqual(setup.data.cargoCount(id), 6, "Waiting with four distinct types cannot make space for coal");
            test.assertValueEqual(setup.mine.inventory().getItem(0).getDamageValue(), 0, "A blocked result does not wear the pickaxe");
            test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(setup.mine.inventory().getItem(0)), 5,
                    "A blocked result never advances the wear count");
            test.assertValueEqual(setup.mine.inventory().getItem(1).getCount(), 2, "A blocked early result does not consume TNT");
            test.assertValueEqual(setup.mine.experience(), 5L, "Only the five accepted fixture loads awarded facility XP");
            test.assertValueEqual(setup.worker.professionExperience(level, mining), 0, "Blocked work awards no personal XP");
            var server = level.getServer();
            server.getDataStorage().saveAndJoin();
            try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                    DataFixers.getDataFixer(), level.registryAccess())) {
                var restored = ColoniesData.get(disk);
                test.assertValueEqual(restored.cargoContents(id).stream().map(ItemStack::getItem).toList(), supplies,
                        "Every cargo type survives reload");
                test.assertValueEqual(restored.cargoContents(id).stream().map(ItemStack::getCount).toList(), List.of(3, 1, 1, 1),
                        "Every cargo quantity survives reload");
            }
            for (int slot = 0; slot < supplies.size(); slot++) {
                setup.warehouse.inventory().setItem(slot, ItemStack.EMPTY);
            }
        }).thenWaitUntil(() -> test.assertTrue(setup.mine.goodsContents().stream().anyMatch(stack -> stack.is(Items.COAL)), "The Mine resumes its focused output after delivery"))
                .thenExecute(() -> {
                    for (Item item : supplies) {
                        test.assertValueEqual(setup.warehouse.inventory().countItem(item), item == Items.APPLE ? 3 : 1,
                                "The mixed trip delivered the original items");
                    }
                    test.assertValueEqual(setup.worker.professionExperience(level, mining), 1, "Only resumed production earns Mining XP");
                    test.assertValueEqual(setup.mine.experience(), 6L, "Delivery adds no facility XP");
                })
                .thenSucceed();
    }

    static void workerUnload(GameTestHelper test) {
        var setup = new MineFixture(test);
        var level = test.getLevel();
        var worker = setup.worker;
        var id = worker.getUUID();
        var mining = ClockworkColonies.id("mine");
        var saved = new CompoundTag[1];
        var reloaded = new MiniatureGolem[1];
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(worker.getState() != net.minecraft.world.entity.animal.golem.CopperGolemState.IDLE,
                        "The worker is in the Mine and starts the cycle"))
                .thenExecuteAfter(70, () -> {
                    var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                    test.assertTrue(worker.saveAsPassenger(output), "Save the active worker before unloading");
                    saved[0] = output.buildResult();
                    worker.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                })
                .thenExecuteAfter(150, () -> {
                    test.assertValueEqual(setup.mine.goodsCount(), 0, "The unloaded worker generated no goods");
                    test.assertValueEqual(setup.mine.experience(), 0L, "The unloaded worker generated no facility XP");
                    reloaded[0] = (MiniatureGolem) EntityType.loadEntityRecursive(saved[0], level, EntitySpawnReason.LOAD, entity -> entity);
                    test.assertTrue(reloaded[0] != null && level.addFreshEntity(reloaded[0]), "Reload the same worker and its identity");
                    test.assertValueEqual(reloaded[0].professionExperience(level, mining), 0, "Unloaded work generated no profession XP");
                })
                .thenExecuteAfter(12, () -> test.assertValueEqual(setup.mine.goodsCount(), 0, "Elapsed unloaded time cannot finish the cycle"))
                .thenExecuteAfter(40, () -> {
                    test.assertValueEqual(setup.mine.goodsCount(), 1, "The original cycle resumes without restarting its full timer");
                    test.assertValueEqual(setup.mine.experience(), 1L, "One cycle completed after resuming");
                    test.assertValueEqual(reloaded[0].professionExperience(level, mining), 1, "The same worker gets exactly one XP");
                })
                .thenSucceed();
    }

    static void masterMiningWear(GameTestHelper test, boolean boosted) {
        var setup = new MineFixture(test);
        var level = test.getLevel();
        var mine = setup.mine;
        var skill = ClockworkColonies.id("mine");
        for (int experience = 0; experience < 1500; experience++) {
            setup.worker.gainExperience(level, skill);
        }
        if (boosted) mine.inventory().setItem(1, new ItemStack(Items.TNT));

        var pickaxe = mine.inventory().getItem(0);
        CustomData.update(DataComponents.CUSTOM_DATA, pickaxe, tag -> tag.putString("test_marker", "keep"));
        var first = new long[1];
        var restoredTool = new ItemStack[1];
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(mine.experience(), 1L, "First master mining cycle"))
                .thenExecute(() -> first[0] = level.getGameTime())
                .thenWaitUntil(() -> test.assertValueEqual(mine.experience(), 2L, "Second master mining cycle"))
                .thenExecute(() -> test.assertValueEqual(level.getGameTime() - first[0], boosted ? 42L : 84L,
                        "Mastery and TNT apply once to the cycle"))
                .thenWaitUntil(() -> test.assertValueEqual(mine.experience(), 4L, "Four completed cycles"))
                .thenExecute(() -> {
                    test.assertValueEqual(pickaxe.getDamageValue(), 0, "Four cycles are below the wear threshold");
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(pickaxe), 1, "The next production cycle triggers wear");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        restoredTool[0] = ColoniesData.get(disk).facility(mine.id()).inventory().getItem(0).copy();
                    }
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(restoredTool[0]), 1, "Partial tool wear survives a world save");
                    mine.inventory().setItem(0, ItemStack.EMPTY);
                })
                .thenExecuteAfter(30, () -> {
                    test.assertValueEqual(mine.experience(), 4L, "Removing the tool pauses production");
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(restoredTool[0]), 1, "Waiting leaves the tool unchanged");
                    mine.inventory().setItem(0, restoredTool[0]);
                })
                .thenWaitUntil(() -> test.assertValueEqual(mine.experience(), 5L, "Work resumes after putting the pickaxe back"))
                .thenExecute(() -> {
                    test.assertValueEqual(restoredTool[0].getDamageValue(), 1, "The fifth completed cycle wears the pickaxe once");
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(restoredTool[0]), 5, "The tool starts a fresh wear interval");
                    test.assertValueEqual(restoredTool[0].get(DataComponents.CUSTOM_DATA).copyTag().getStringOr("test_marker", ""),
                            "keep", "Wear preserves other tool data");
                }).thenSucceed();
    }

    static void reserveBoundary(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var packs = new java.util.ArrayList<>(server.getPackRepository().getSelectedIds());
        var override = "file/boost-boundary";
        test.assertTrue(packs.remove(override), "The boost override data pack is enabled");
        // The test server enables packs by name. Give the fixture priority over the bundled defaults.
        packs.add(override);
        server.reloadResources(packs).join();

        var setup = new MineFixture(test);
        var mine = setup.mine;
        mine.inventory().setItem(1, new ItemStack(Items.TNT, 2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(mine.boostRemaining(), 16, "First active tick charges TNT"))
                .thenExecuteAfter(16, () -> {
                    test.assertValueEqual(mine.boostRemaining(), 0, "First reserve expires during work");
                    test.assertValueEqual(mine.inventory().getItem(1).getCount(), 1, "Second TNT is still in the slot");
                }).thenExecuteAfter(1, () -> {
                    test.assertValueEqual(mine.boostRemaining(), 16, "Next active tick refills the reserve");
                    test.assertTrue(mine.inventory().getItem(1).isEmpty(), "Second TNT charged exactly once");
                }).thenExecuteAfter(16, () -> test.assertValueEqual(mine.boostRemaining(), 0, "Second reserve expires"))
                .thenExecuteAfter(31, () -> test.assertValueEqual(mine.experience(), 0L, "99 units of work are incomplete"))
                .thenExecuteAfter(1, () -> test.assertValueEqual(mine.experience(), 1L, "Remaining work finishes at normal speed"))
                .thenSucceed();
    }

    private static final class MineFixture {
        private final ColoniesData data;
        private final ColoniesData.Facility mine;
        private final ColoniesData.Facility warehouse;
        private final MiniatureGolem worker;

        MineFixture(GameTestHelper test) {
            var level = test.getLevel();
            var player = new MenuPlayer(level, "ClockworkBatch");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
            place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
            place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
            mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
            warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
            worker = recruit(test, player, STATUE);
            worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(mine)));
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
            use(test, player, MINE, new ItemStack(Items.IRON_PICKAXE));
            action(test, player, mine, MINE, "assign", worker.getUUID());
            focus(test, player, Items.COAL);
            data = ColoniesData.get(level);
        }

        void fillWarehouse() {
            for (int slot = 0; slot < warehouse.inventory().getContainerSize(); slot++) {
                warehouse.inventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
        }
    }
}
