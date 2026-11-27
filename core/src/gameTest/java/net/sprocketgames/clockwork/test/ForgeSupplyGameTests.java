package net.sprocketgames.clockwork.test;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.ForgeCatalog;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;

import static net.sprocketgames.clockwork.test.PhaseFiveGameTests.facility;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class ForgeSupplyGameTests {
    private ForgeSupplyGameTests() {}

    static void haulerToolAndBoost(GameTestHelper test) {
        var fixture = new Fixture(test);
        var hauler = recruit(test, fixture.player, STATUE.south());
        var farmPos = MINE.north(3);
        place(test, fixture.player, farmPos, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = facility(test, farmPos);
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        var stock = fixture.warehouse.inventory();
        stock.setItem(2, new ItemStack(Items.IRON_HOE));
        stock.setItem(3, new ItemStack(Items.BONE_MEAL, 32));
        stock.setItem(4, new ItemStack(Items.CARROT, 8));
        fixture.staffWarehouse(hauler, true);
        fixture.player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(farmPos.north())));
        action(test, fixture.player, farm, farmPos, "assign", fixture.metallurgist.getUUID());
        fixture.metallurgist.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargoContents(hauler.getUUID()).stream()
                        .anyMatch(stack -> stack.is(Items.IRON_HOE)), "The hauler gets the replacement hoe"))
                .thenExecute(() -> {
                    var cargo = fixture.data.cargoContents(hauler.getUUID());
                    test.assertTrue(cargo.stream().anyMatch(stack -> stack.is(Items.BONE_MEAL) && stack.getCount() > 1),
                            "The same trip carries a useful batch of bone meal");
                    test.assertValueEqual(fixture.data.cargoCount(fixture.metallurgist.getUUID()), 0, "The farmer leaves the restock to the hauler");
                })
                .thenWaitUntil(() -> test.assertTrue(farm.inventory().getItem(farm.kind().workplaceToolSlot()).is(Items.IRON_HOE),
                        "The hoe reaches the equipped slot"))
                .thenExecute(() -> {
                    test.assertTrue(farm.inventory().getItem(farm.kind().boneMealSlot()).is(Items.BONE_MEAL),
                            "The bone meal reaches its own slot on the same delivery");
                    test.assertValueEqual(stock.countItem(Items.CARROT), 8, "The hauler leaves player-selected crops alone");
                    test.assertValueEqual(stock.countItem(Items.IRON_HOE), 0, "The transferred tool is present only at the farm");
                })
                .thenSucceed();
    }

    static void selfReplacementTool(GameTestHelper test) {
        var fixture = new Fixture(test);
        var farmPos = MINE.north(3);
        place(test, fixture.player, farmPos, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = facility(test, farmPos);
        var stock = fixture.warehouse.inventory();
        stock.setItem(2, new ItemStack(Items.BONE_MEAL));
        fixture.player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(farmPos.north())));
        action(test, fixture.player, farm, farmPos, "assign", fixture.metallurgist.getUUID());
        fixture.metallurgist.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        test.startSequence().thenExecuteAfter(110, () -> {
                    test.assertValueEqual(stock.countItem(Items.BONE_MEAL), 1, "One optional boost by itself does not trigger a trip");
                    test.assertValueEqual(fixture.data.cargoCount(fixture.metallurgist.getUUID()), 0, "No trivial fetch started");
                    stock.setItem(3, new ItemStack(Items.STONE_HOE));
                })
                .thenWaitUntil(() -> test.assertTrue(farm.inventory().getItem(farm.kind().workplaceToolSlot()).is(Items.STONE_HOE),
                        "Without a hauler the farmer fetches a missing tool"))
                .thenExecute(() -> {
                    test.assertValueEqual(stock.countItem(Items.STONE_HOE), 0, "The farmer withdraws one tool");
                    test.assertValueEqual(farm.inventory().countItem(Items.BONE_MEAL), 1, "A small top-up can ride with an essential tool");
                })
                .thenSucceed();
    }

    static void selfRepairSupplies(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var stationPos = MINE.north(3);
        place(test, fixture.player, stationPos, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        var station = facility(test, stationPos);
        fixture.warehouse.inventory().clearContent();
        fixture.warehouse.inventory().setItem(0, new ItemStack(ColoniesContent.GEAR_ASSEMBLY.get(), 4));
        fixture.warehouse.inventory().setItem(1, new ItemStack(ColoniesContent.LUBRICANT.get(), 4));
        fixture.staffForge();
        fixture.metallurgist.setMaintenance(level, 15, 15);
        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertValueEqual(station.inventory().countItem(ColoniesContent.GEAR_ASSEMBLY.get()), 4,
                            "A worker due for service brings repair parts to the empty station");
                    test.assertValueEqual(station.inventory().countItem(ColoniesContent.LUBRICANT.get()), 4,
                            "The same supply run brings grease");
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.metallurgist.condition(level) > 15
                        && fixture.metallurgist.lubrication(level) > 15, "The worker uses the supplies and returns to service"))
                .thenExecute(() -> {
                    test.assertValueEqual(station.inventory().countItem(ColoniesContent.GEAR_ASSEMBLY.get()), 3,
                            "The service consumes exactly one repair part");
                    test.assertValueEqual(station.inventory().countItem(ColoniesContent.LUBRICANT.get()), 3,
                            "The service consumes exactly one grease");
                })
                .thenSucceed();
    }

    static void adminBuildingLevels(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var player = fixture.player;
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withEntity(player).withLevel(level)
                .withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS);
        aimAt(test, player, MINE);
        commands.performPrefixedCommand(source, "clockwork upgrade");
        test.assertValueEqual(fixture.forge.level(), 2, "The admin upgrade bypasses kits and XP");
        fixture.forge.inventory().setItem(ForgeCatalog.FIRST_INPUT + 1, new ItemStack(Items.RAW_GOLD));
        commands.performPrefixedCommand(source, "clockwork downgrade");
        test.assertValueEqual(fixture.forge.level(), 2, "The downgrade preserves inventory in the slot it would lock");
        fixture.forge.inventory().removeItemNoUpdate(ForgeCatalog.FIRST_INPUT + 1);
        commands.performPrefixedCommand(source, "clockwork downgrade");
        commands.performPrefixedCommand(source, "clockwork downgrade");
        test.assertValueEqual(fixture.forge.level(), 1, "The Forge can return to Level 1 and goes no lower");

        aimAt(test, player, HALL);
        commands.performPrefixedCommand(source, "clockwork upgrade");
        var data = net.sprocketgames.clockwork.core.townhall.TownHallData.get(level);
        var origin = test.absolutePos(HALL);
        test.assertValueEqual(data.at(level, origin).level(), 2, "Admin can advance the Town Hall before its checklist is ready");
        aimAt(test, player, HALL);
        commands.performPrefixedCommand(source, "clockwork upgrade");
        test.assertValueEqual(data.at(level, origin).level(), 3, "The admin can build the tower");
        aimAt(test, player, HALL);
        commands.performPrefixedCommand(source, "clockwork upgrade");
        test.assertValueEqual(data.at(level, origin).level(), 3, "The Town Hall level is capped");
        commands.performPrefixedCommand(source, "clockwork downgrade");
        test.assertValueEqual(data.at(level, origin).level(), 2, "The tower can shrink without destroying the Town Hall record");
        test.assertValueEqual(net.sprocketgames.clockwork.core.townhall.TownHallBlock.stage(level.getBlockState(origin)),
                net.sprocketgames.clockwork.core.townhall.TownHallPlot.Stage.HALL, "The lower Town Hall model is restored");
        test.succeed();
    }

    private static void aimAt(GameTestHelper test, MenuPlayer player, BlockPos target) {
        var pos = test.absolutePos(target);
        var shape = test.getLevel().getBlockState(pos).getShape(test.getLevel(), pos);
        var box = shape.toAabbs().getFirst();
        var center = box.getCenter().add(pos.getX(), pos.getY(), pos.getZ());
        player.snapTo(center.add(0, 1, 0));
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, center);
    }

    static void pickupWithSupplies(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var hauler = recruit(test, fixture.player, STATUE.south());
        var forgeWorker = fixture.metallurgist;
        fixture.forge.inventory().setItem(ForgeCatalog.FIRST_INPUT, new ItemStack(Items.RAW_COPPER, 4));
        fixture.forge.inventory().setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL, 4));
        fixture.staffForge();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(
                        net.sprocketgames.clockwork.colonies.FacilityBlock.find(level, forgeWorker.blockPosition(),
                                level.getBlockState(forgeWorker.blockPosition())) == fixture.forge, "The metallurgist enters the Forge"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.data.produce(level, forgeWorker.getUUID(), new ItemStack(Items.COPPER_INGOT, 6)),
                            "The metallurgist has a finished load waiting");
                    fixture.staffWarehouse(hauler, true);
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargoContents(hauler.getUUID()).stream().anyMatch(stack -> stack.is(Items.RAW_COPPER)),
                        "The hauler leaves the Warehouse for the pickup with raw copper"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.data.cargoContents(hauler.getUUID()).stream().anyMatch(stack -> stack.is(Items.COAL)),
                            "Fuel rides with the raw copper");
                    test.assertTrue(fixture.data.cargo(forgeWorker.getUUID()).is(Items.COPPER_INGOT),
                            "The finished load stays with the metallurgist for pickup");
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(hauler.getUUID()).is(Items.COPPER_INGOT),
                        "The hauler drops off the supplies and takes the finished load on the same visit"))
                .thenExecute(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 0,
                        "The raw copper is withdrawn once"))
                .thenWaitUntil(() -> test.assertTrue(fixture.warehouse.inventory().countItem(Items.COPPER_INGOT) >= 6,
                        "The finished goods reach the Warehouse"))
                .thenSucceed();
    }

    static void selfSupply(GameTestHelper test) {
        var fixture = new Fixture(test);
        fixture.warehouse.inventory().setItem(0, new ItemStack(Items.RAW_GOLD, 2));
        fixture.warehouse.inventory().setItem(1, new ItemStack(Items.COAL));
        fixture.warehouse.inventory().setItem(2, new ItemStack(Items.RAW_COPPER));
        fixture.warehouse.inventory().setItem(3, new ItemStack(Items.COAL, 20));
        fixture.warehouse.inventory().setItem(4, new ItemStack(Items.RAW_COPPER));
        fixture.focus(Items.COPPER_INGOT);
        fixture.staffForge();
        var worker = fixture.metallurgist;
        var data = fixture.data;
        int capacity = 12 + worker.workBonus(test.getLevel(), ClockworkColonies.id("forge"), GolemBonus.CARGO);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(data.cargo(worker.getUUID()).is(Items.RAW_COPPER),
                        "The Metallurgist fetches raw materials when there is no hauler"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 0, "Pickup withdraws stock once");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_GOLD), 2,
                            "The Metallurgist skips materials for unselected outputs");
                    test.assertTrue(fixture.forge.inventory().getItem(ForgeCatalog.FIRST_INPUT).isEmpty(), "Raw materials are still in transit");
                    test.assertTrue(fixture.forge.inventory().getItem(ForgeCatalog.FUEL_SLOT).isEmpty(), "Fuel is still in transit too");
                    test.assertValueEqual(data.cargoCount(worker.getUUID()), capacity, "A combined supply run fills the golem's cargo");
                    test.assertValueEqual(data.cargoContents(worker.getUUID()).stream().filter(stack -> stack.is(Items.COAL))
                            .mapToInt(ItemStack::getCount).sum(), capacity - 2, "The same worker carries fuel alongside the material");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COAL), 21 - (capacity - 2),
                            "Matching coal stacks contribute to the same load and excess stays in storage");
                    var level = test.getLevel();
                    test.assertTrue(net.sprocketgames.clockwork.colonies.FacilityBlock.find(level, worker.blockPosition(),
                            level.getBlockState(worker.blockPosition())) == fixture.warehouse, "Stock was picked up inside the Warehouse");
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 2,
                        "The first trip stocks the Forge"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.forge.inventory().countItem(Items.COAL), capacity - 2,
                            "Fuel unloads alongside the raw copper on the first trip");
                    var level = test.getLevel();
                    test.assertTrue(net.sprocketgames.clockwork.colonies.FacilityBlock.find(level, worker.blockPosition(),
                            level.getBlockState(worker.blockPosition())) == fixture.forge,
                            "The metallurgist returns through the centre and unloads inside the Forge");
                    test.assertTrue(worker.distanceToSqr(ProducerWork.transferPoint(level, worker, fixture.forge)) > 0.15 * 0.15,
                            "The metallurgist leaves the side stop free");
                })
                .thenWaitUntil(() -> test.assertTrue(data.cargo(worker.getUUID()).is(Items.COPPER_INGOT),
                        "The metallurgist starts making ingots from the first load"))
                .thenExecute(() -> fixture.warehouse.inventory().setItem(2, new ItemStack(Items.RAW_COPPER, 3)))
                .thenWaitUntil(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COPPER_INGOT), 2,
                        "Finished ingots arrive through the existing Warehouse delivery route"))
                .thenExecute(() -> {
                    test.assertValueEqual(worker.professionExperience(test.getLevel(), ClockworkColonies.id("forge")),
                            2, "Fetching supplies grants no Metallurgy XP");
                    test.assertFalse(data.hasHaulerSuppliedProduction(fixture.forge.settlement()),
                            "A metallurgist supplying their own Forge earns no hauler milestone");
                    test.assertValueEqual(worker.diagnostic(test.getLevel()).state(),
                            Component.translatable("clockwork_colonies.diagnostic.state.to_stock"),
                            "The metallurgist starts restocking as soon as its delivery is complete");
                })
                .thenWaitUntil(() -> test.assertTrue(data.cargo(worker.getUUID()).is(Items.RAW_COPPER),
                        "The metallurgist collects the next material load at the Warehouse"))
                .thenExecute(() -> test.assertTrue(data.cargo(worker.getUUID()).is(Items.RAW_COPPER),
                        "The return load contains the newly stocked material"))
                .thenSucceed();
    }

    static void metallurgistKeepsSmelting(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        aimAt(test, fixture.player, MINE);
        var command = level.getServer().createCommandSourceStack().withEntity(fixture.player).withLevel(level)
                .withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS);
        level.getServer().getCommands().performPrefixedCommand(command, "clockwork upgrade");
        level.getServer().getCommands().performPrefixedCommand(command, "clockwork upgrade");
        fixture.focus(Items.GOLD_INGOT);
        fixture.focus(Items.COPPER_INGOT);
        fixture.focus(Items.IRON_INGOT);
        var forge = fixture.forge.inventory();
        var warehouse = fixture.warehouse.inventory();
        int copper = ForgeCatalog.FIRST_INPUT + 1;
        int iron = copper + 1;
        forge.setItem(copper, new ItemStack(Items.RAW_COPPER, 48));
        forge.setItem(iron, new ItemStack(Items.RAW_IRON, 48));
        forge.setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL, 48));
        warehouse.clearContent();
        warehouse.setItem(0, new ItemStack(Items.RAW_GOLD));
        fixture.staffForge();
        var worker = fixture.metallurgist;
        var fetching = Component.translatable("clockwork_colonies.diagnostic.state.to_stock");
        test.startSequence()
                .thenExecuteAfter(110, () -> {
                    test.assertTrue(fixture.forge.canSmelt(level), "Other focused inputs can still be smelted");
                    test.assertFalse(worker.diagnostic(level).state().equals(fetching),
                            "An empty gold slot does not send the metallurgist to the Warehouse");
                    test.assertValueEqual(warehouse.countItem(Items.RAW_GOLD), 1, "The gold stays in storage");
                    forge.setItem(copper, ItemStack.EMPTY);
                    forge.setItem(iron, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertTrue(worker.diagnostic(level).state().equals(fetching),
                        "The metallurgist starts fetching after the Forge runs out of materials"))
                .thenExecute(() -> forge.setItem(copper, new ItemStack(Items.RAW_COPPER, 48)))
                .thenWaitUntil(() -> test.assertTrue(ProducerWork.batchProgress(level, worker).isPresent(),
                        "The metallurgist returns to work after copper is supplied during the trip"))
                .thenExecute(() -> {
                    test.assertValueEqual(warehouse.countItem(Items.RAW_GOLD), 1, "The interrupted trip leaves the gold in storage");
                    forge.setItem(copper, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(worker.getUUID()).is(Items.RAW_GOLD),
                        "The metallurgist can still fetch the only available material when smelting stops"))
                .thenSucceed();
    }

    static void haulerSupply(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var first = recruit(test, fixture.player, STATUE.south());
        var id = first.getUUID();
        var hauling = ClockworkColonies.id("hauling");
        fixture.warehouse.inventory().setItem(1, ItemStack.EMPTY);
        fixture.staffForge();
        fixture.staffWarehouse(first, true);
        var menu = (WarehouseMenu) fixture.player.containerMenu;
        test.assertTrue(menu.clickMenuButton(fixture.player, WarehouseMenu.lockButton(0, true)), "Reserve copper for golem delivery");
        var entity = new java.util.concurrent.atomic.AtomicReference<>(first);
        var save = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(id).is(Items.RAW_COPPER), "The available hauler takes the supply trip"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.data.cargoCount(fixture.metallurgist.getUUID()), 0, "The Forge worker does not duplicate the haul");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        test.assertValueEqual(ColoniesData.get(disk).cargoCount(id), 2, "The load survives a saved-data reload");
                        test.assertValueEqual(ColoniesData.get(disk).facility(fixture.warehouse.id()).inventory().countItem(Items.RAW_COPPER),
                                0, "The saved Warehouse does not also own that stock");
                    }
                    first.saveWithoutId(save);
                    first.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                })
                .thenExecuteAfter(35, () -> {
                    test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 0, "An unloaded worker cannot deliver");
                    test.assertValueEqual(fixture.data.cargoCount(id), 2, "Both raw materials stay with that identity");
                    var loaded = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
                    loaded.setUUID(id);
                    loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), save.buildResult()));
                    test.assertTrue(level.addFreshEntity(loaded), "Reload the hauler with the same identity");
                    entity.set(loaded);
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 2, "The reloaded hauler finishes the trip"))
                .thenExecute(() -> {
                    test.assertValueEqual(entity.get().professionExperience(level, hauling), 1, "Inbound transport awards one Hauling XP");
                    test.assertValueEqual(fixture.warehouse.experience(), 0L, "Inbound supply is not a Warehouse deposit");
                    test.assertFalse(fixture.data.hasHaulerSuppliedProduction(fixture.forge.settlement()),
                            "Delivery alone does not complete the milestone");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var saved = ColoniesData.get(disk);
                        ColonyAdvancementGameTests.finishForgeMilestone(level, saved, saved.facility(fixture.forge.id()));
                        test.assertTrue(saved.hasHaulerSuppliedProduction(fixture.forge.settlement()),
                                "The delivery is saved and can qualify a later batch");
                    }
                    fixture.warehouse.inventory().setItem(0, new ItemStack(Items.RAW_COPPER, 4));
                    fixture.warehouse.inventory().setItem(1, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargoContents(id).stream().anyMatch(stack -> stack.is(Items.COAL)),
                        "The hauler collects fuel when the Forge still has copper"))
                .thenExecute(() -> {
                    fixture.releaseForge();
                    fixture.staffWarehouse(entity.get(), false);
                    test.assertValueEqual(fixture.data.cargoCount(id), 5,
                            "The trip triggered by low fuel carries coal and tops up material");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COAL), 0, "Release does not teleport the fuel");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 0, "Release does not teleport the top-up");
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COAL), 1,
                        "The released hauler returns the fuel"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 4, "The material top-up is returned too");
                    test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 2, "The returned material never reached the Forge");
                    test.assertTrue(fixture.forge.inventory().getItem(ForgeCatalog.FUEL_SLOT).isEmpty(), "The returned fuel never reached the Forge");
                    test.assertValueEqual(entity.get().professionExperience(level, hauling), 1, "Returning cancelled supplies awards no XP");
                    test.assertValueEqual(fixture.data.cargoCount(id), 0, "The returned cargo is cleared exactly once");
                    test.assertFalse(fixture.data.hasHaulerSuppliedProduction(fixture.forge.settlement()), "A returned load never completes the milestone");
                    fixture.staffForge();
                    fixture.warehouse.inventory().clearContent();
                    fixture.forge.inventory().setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.hasHaulerSuppliedProduction(fixture.forge.settlement()),
                        "Producing with the delivered copper completes the milestone"))
                .thenExecute(() -> {
                    fixture.releaseForge();
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        test.assertTrue(ColoniesData.get(disk).hasHaulerSuppliedProduction(fixture.forge.settlement()),
                                "Removing staffing preserves the completed milestone on disk");
                    }
                })
                .thenSucceed();
    }

    static void multipleSupplyFocuses(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        aimAt(test, fixture.player, MINE);
        var command = level.getServer().createCommandSourceStack().withEntity(fixture.player).withLevel(level)
                .withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS);
        level.getServer().getCommands().performPrefixedCommand(command, "clockwork upgrade");
        level.getServer().getCommands().performPrefixedCommand(command, "clockwork upgrade");
        test.assertValueEqual(fixture.forge.level(), 3, "Open three Forge input slots");
        var menu = fixture.forgeMenu();
        test.assertTrue(menu.view().focusInputs().isEmpty(), "No material hints appear before an output is selected");
        focus(test, fixture.player, Items.COPPER_INGOT);
        test.assertValueEqual(menu.view().focusInputs(), List.of(Optional.of(Items.RAW_COPPER)), "One selection sends one material hint");
        focus(test, fixture.player, Items.GOLD_INGOT);
        focus(test, fixture.player, Items.IRON_INGOT);
        var expectedHints = List.of(Optional.of(Items.RAW_COPPER), Optional.of(Items.RAW_GOLD), Optional.of(Items.RAW_IRON));
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            WorkplaceView.Update.STREAM_CODEC.encode(buffer, new WorkplaceView.Update(menu.containerId, menu.view()));
            var synced = WorkplaceView.Update.STREAM_CODEC.decode(buffer).view();
            test.assertValueEqual(synced.focusInputs(), expectedHints, "The client receives the raw materials in selection order");
        } finally {
            buffer.release();
        }

        int copper = ForgeCatalog.FIRST_INPUT;
        int gold = copper + 1;
        int iron = copper + 2;
        var forge = fixture.forge.inventory();
        var warehouse = fixture.warehouse.inventory();
        // Start with a Forge that was filled with duplicate inputs before the new restock rules.
        forge.setItem(copper, new ItemStack(Items.RAW_COPPER, 40));
        forge.setItem(gold, new ItemStack(Items.RAW_COPPER));
        forge.setItem(iron, new ItemStack(Items.RAW_COPPER));
        forge.setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL, 33));
        warehouse.setItem(0, new ItemStack(Items.RAW_COPPER, 64));
        warehouse.setItem(1, new ItemStack(Items.COAL, 64));

        var hauler = recruit(test, fixture.player, STATUE.south());
        fixture.staffForge();
        fixture.staffWarehouse(hauler, true);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(forge.getItem(gold).isEmpty() && forge.getItem(iron).isEmpty(),
                        "The existing copper finishes smelting and the reserved slots stay open"))
                .thenExecuteAfter(85, () -> {
                    test.assertTrue(forge.getItem(gold).isEmpty() && forge.getItem(iron).isEmpty(),
                            "No second or third copper stack is brought while the other materials are unavailable");
                    test.assertTrue(forge.getItem(copper).getCount() >= 32, "The available copper remains above its restock threshold");
                    warehouse.setItem(2, new ItemStack(Items.RAW_GOLD, 3));
                    warehouse.setItem(3, new ItemStack(Items.RAW_IRON, 4));
                })
                .thenWaitUntil(() -> test.assertTrue(java.util.stream.Stream.of(hauler, fixture.metallurgist)
                                .map(worker -> fixture.data.cargoContents(worker.getUUID()))
                                .anyMatch(load -> load.stream().anyMatch(stack -> stack.is(Items.RAW_GOLD))
                                        && load.stream().anyMatch(stack -> stack.is(Items.RAW_IRON))),
                        "A single trip carries both missing materials while the Forge still has copper"))
                .thenWaitUntil(() -> test.assertTrue(forge.getItem(gold).is(Items.RAW_GOLD) && forge.getItem(iron).is(Items.RAW_IRON),
                        "The mixed delivery goes to the two selected slots"))
                .thenExecute(() -> {
                    test.assertTrue(forge.getItem(copper).is(Items.RAW_COPPER), "The first selected material keeps its own slot");
                    test.assertValueEqual(warehouse.countItem(Items.RAW_COPPER), 64, "The trip leaves excess copper in storage");
                })
                .thenSucceed();
    }

    static void supplyFocus(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var hauler = recruit(test, fixture.player, STATUE.south());
        var id = hauler.getUUID();
        fixture.warehouse.inventory().setItem(0, new ItemStack(Items.RAW_GOLD, 2));
        fixture.warehouse.inventory().setItem(2, new ItemStack(Items.RAW_COPPER, 2));
        fixture.warehouse.inventory().setItem(3, new ItemStack(Items.RAW_IRON, 2));
        fixture.warehouse.inventory().setItem(4, new ItemStack(Items.RAW_COPPER, 18));

        var menu = fixture.forgeMenu();
        test.assertTrue(menu.view().outputs().stream().anyMatch(output -> output.item() == Items.IRON_INGOT),
                "An empty Forge lists recipe outputs");
        test.assertTrue(menu.view().outputs().stream().anyMatch(output -> output.item() == Items.BRICK),
                "The Forge lists the output of the test data pack recipe");
        test.assertFalse(menu.selectFocus(fixture.player, menu.view().revision(), Optional.of(Items.DIAMOND)),
                "Players can only select available recipe outputs");
        focus(test, fixture.player, Items.BRICK);
        test.assertValueEqual(menu.view().focusInputs(), List.of(Optional.of(Items.CLAY_BALL)), "A datapack recipe supplies the ghost ingredient");
        test.assertTrue(menu.selectFocus(fixture.player, menu.view().revision(), Optional.empty()), "Clear the Forge focus");
        test.assertTrue(menu.view().focusInputs().isEmpty(), "Clearing the focus clears the material hints");
        focus(test, fixture.player, Items.COPPER_INGOT);
        fixture.staffForge();
        fixture.staffWarehouse(hauler, true);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(id).is(Items.RAW_COPPER), "Haul copper for the first selection"))
                .thenExecute(() -> {
                    int capacity = 12 + hauler.workBonus(level, ClockworkColonies.id("hauling"), GolemBonus.CARGO);
                    test.assertValueEqual(fixture.data.cargoCount(id), capacity, "A mixed run fills a hauler's cargo from matching stacks");
                    test.assertTrue(fixture.data.cargoContents(id).stream().anyMatch(stack -> stack.is(Items.COAL)),
                            "A hauler can carry fuel and material together");
                    fixture.focus(Items.IRON_INGOT);
                    test.assertValueEqual(fixture.forge.focuses(), List.of(Items.IRON_INGOT), "A Level 1 selection replaces the previous focus");
                    var currentMenu = (WorkplaceMenu) fixture.player.containerMenu;
                    test.assertTrue(currentMenu.getSlot(ForgeCatalog.FIRST_INPUT).mayPlace(new ItemStack(Items.RAW_COPPER)),
                            "Players can still load a different material by hand");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var saved = ColoniesData.get(disk);
                        test.assertValueEqual(saved.facility(fixture.forge.id()).focuses(), List.of(Items.IRON_INGOT),
                                "The Forge focus survives loading persisted data");
                        test.assertTrue(saved.cargoContents(id).stream().anyMatch(stack -> stack.is(Items.COAL))
                                        && saved.cargoContents(id).stream().anyMatch(stack -> stack.is(Items.RAW_COPPER)),
                                "The saved supply load retains both fuel and material");
                    }
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 20,
                        "The old load returns to the Warehouse"))
                .thenWaitUntil(() -> test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_IRON), 2,
                        "The Forge receives iron for the new selection"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_GOLD), 2, "Unselected gold stays in storage");
                    test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 0, "The old load never reaches the Forge");
                })
                .thenSucceed();
    }

    static void brokenFarmerHandoff(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var farmPos = new BlockPos(5, 1, 4);
        place(test, fixture.player, farmPos, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = facility(test, farmPos);
        var farmer = recruit(test, fixture.player, STATUE.south());
        var hauler = recruit(test, fixture.player, STATUE.south(2));
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        test.assertTrue(fixture.data.assign(farm, farmer.getUUID()), "Staff the Farm");
        farm.inventory().setItem(farm.kind().workplaceToolSlot(), new ItemStack(Items.IRON_HOE));
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        var id = hauler.getUUID();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(
                        net.sprocketgames.clockwork.colonies.FacilityBlock.find(level, farmer.blockPosition(),
                                level.getBlockState(farmer.blockPosition())) == farm, "The farmer enters the Farm"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.data.produce(level, farmer.getUUID(), new ItemStack(Items.WHEAT, 10)), "Queue crop cargo");
                    fixture.staffForge();
                    fixture.staffWarehouse(hauler, true);
                })
                .thenWaitUntil(() -> test.assertValueEqual(hauler.diagnostic(level).state(),
                        Component.translatable("clockwork_colonies.diagnostic.state.to_pickup"), "The hauler claims the Farm pickup"))
                .thenExecute(() -> farmer.setCondition(level, 0))
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargoContents(id).stream().anyMatch(stack -> stack.is(Items.COAL)),
                        "The hauler skips the broken farmer and collects Forge supplies"))
                .thenWaitUntil(() -> test.assertValueEqual(fixture.forge.inventory().countItem(Items.RAW_COPPER), 2,
                        "The hauler finishes the next job"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.forge.inventory().countItem(Items.COAL), 1, "The next job carries both supplies");
                    test.assertValueEqual(fixture.data.cargoCount(farmer.getUUID()), 10, "The broken farmer keeps its cargo");
                    test.assertValueEqual(hauler.diagnostic(level).lastSkip(),
                            Component.translatable("clockwork_colonies.diagnostic.skipped_at", farm.displayName(),
                                    Component.translatable("clockwork_colonies.diagnostic.skip.worker_broken")),
                            "Inspect reports why the previous pickup was skipped");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.WHEAT), 0, "The broken worker did not hand off items");
                })
                .thenSucceed();
    }

    static void blockedColdForge(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var hauler = recruit(test, fixture.player, STATUE.south());
        fixture.warehouse.inventory().setItem(0, new ItemStack(Items.RAW_COPPER, 32));
        fixture.warehouse.inventory().setItem(1, new ItemStack(Items.COAL, 32));
        fixture.staffForge();
        var entrance = ProducerWork.entrance(fixture.forge);
        fixture.metallurgist.snapTo(Vec3.atBottomCenterOf(entrance.north()));
        var firstStop = ProducerWork.transferPoint(level, hauler, fixture.forge);
        test.assertTrue(firstStop != null, "The Forge has a clear handoff before the obstruction");
        var firstBlocked = stopWaypoint(fixture.forge, firstStop);
        level.setBlockAndUpdate(firstBlocked, Blocks.STONE.defaultBlockState());
        var secondStop = ProducerWork.transferPoint(level, hauler, fixture.forge);
        test.assertTrue(secondStop != null, "The other side is still open");
        var secondBlocked = stopWaypoint(fixture.forge, secondStop);
        level.setBlockAndUpdate(secondBlocked, Blocks.STONE.defaultBlockState());
        fixture.staffWarehouse(hauler, true);
        int capacity = 12 + hauler.workBonus(level, ClockworkColonies.id("hauling"), GolemBonus.CARGO);
        test.startSequence()
                .thenExecuteAfter(135, () -> {
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COAL), 32,
                            "A blocked Forge does not keep withdrawing fuel");
                    test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.RAW_COPPER), 32,
                            "A blocked Forge does not keep withdrawing material");
                    level.removeBlock(secondBlocked, false);
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), capacity, "The hauler loads once one side is clear"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.data.cargoContents(hauler.getUUID()).stream().filter(stack -> stack.is(Items.COAL))
                            .mapToInt(ItemStack::getCount).sum(), 2, "A cold Forge gets two coal for a full starter load");
                    test.assertValueEqual(fixture.data.cargoContents(hauler.getUUID()).stream().filter(stack -> stack.is(Items.RAW_COPPER))
                            .mapToInt(ItemStack::getCount).sum(), capacity - 2, "The rest of the load is raw copper");
                    hauler.setCondition(level, 0);
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(fixture.metallurgist.getUUID()).is(Items.RAW_COPPER),
                        "Another golem can take over the stalled supply job"))
                .thenExecute(() -> {
                    test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), capacity, "The stranded carrier keeps its original load");
                    hauler.setCondition(level, 100);
                })
                .thenWaitUntil(() -> test.assertValueEqual(hauler.diagnostic(level).state(),
                        Component.translatable("clockwork_colonies.diagnostic.state.return"),
                        "The recovered carrier returns its load after another golem took the job"))
                .thenWaitUntil(() -> test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 0,
                        "The original load returns to storage safely"))
                .thenSucceed();
    }

    static void restockThreshold(GameTestHelper test) {
        var fixture = new Fixture(test);
        var level = test.getLevel();
        var hauler = recruit(test, fixture.player, STATUE.south());
        var hauling = ClockworkColonies.id("hauling");
        for (int xp = 0; xp < 1500; xp++) hauler.gainExperience(level, hauling);
        int capacity = 60 + hauler.workBonus(level, hauling, GolemBonus.CARGO);
        var available = fixture.warehouse.inventory();
        var forge = fixture.forge.inventory();
        forge.setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL, 32));
        forge.setItem(ForgeCatalog.FIRST_INPUT, new ItemStack(Items.RAW_COPPER, 32));
        available.setItem(0, new ItemStack(Items.RAW_COPPER, 64));
        available.setItem(1, new ItemStack(Items.COAL, 64));
        fixture.staffForge();
        fixture.staffWarehouse(hauler, true);
        test.startSequence()
                .thenExecuteAfter(55, () -> {
                    test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 0, "Exactly 32 of each supply needs no top-up");
                    forge.setItem(ForgeCatalog.FIRST_INPUT, new ItemStack(Items.RAW_COPPER, 31));
                    // Leave enough fuel for one batch without also crossing the fuel threshold mid-trip.
                    forge.setItem(ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL, 33));
                })
                .thenExecuteAfter(85, () -> {
                    test.assertTrue(fixture.forge.canSmelt(level), "The Forge can keep working while room opens up");
                    test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), 0,
                            "A master waits when less than a full load fits and the Forge is running");
                    test.assertValueEqual(available.countItem(Items.RAW_COPPER), 64, "No undersized trip withdrew material");
                    forge.setItem(ForgeCatalog.FIRST_INPUT, new ItemStack(Items.RAW_COPPER, 64 - capacity));
                })
                .thenWaitUntil(() -> test.assertValueEqual(fixture.data.cargoCount(hauler.getUUID()), capacity,
                        "The hauler takes a full load when enough room opens up"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.data.cargoContents(hauler.getUUID()).stream().allMatch(stack -> stack.is(Items.RAW_COPPER)),
                            "The load only tops up the low material");
                    test.assertValueEqual(available.countItem(Items.COAL), 64, "Fuel at the threshold stays in the Warehouse");
                })
                .thenSucceed();
    }

    static void simultaneousForgeHandoffs(GameTestHelper test) {
        var fixture = new Fixture(test);
        var secondWarehousePos = WAREHOUSE.east(4);
        place(test, fixture.player, secondWarehousePos, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var second = facility(test, secondWarehousePos);
        var supplier = recruit(test, fixture.player, STATUE.south());
        var collector = recruit(test, fixture.player, STATUE.south(2));
        var level = test.getLevel();
        fixture.staffForge();
        fixture.staffWarehouse(supplier, true);
        var preferred = ProducerWork.transferPoint(level, supplier, fixture.forge);
        test.assertTrue(preferred != null, "The Forge has a clear preferred handoff");
        var unloading = new Vec3[2];
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(fixture.data.cargo(supplier.getUUID()).is(Items.RAW_COPPER),
                        "One hauler has already collected the supplies"))
                .thenExecute(() -> {
                    test.assertTrue(fixture.data.storeGoods(level, fixture.metallurgist.getUUID(), fixture.forge,
                            new ItemStack(Items.GOLD_INGOT), 12), "There is a separate finished load to pick up");
                    fixture.player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(secondWarehousePos.north())));
                    use(test, fixture.player, secondWarehousePos, ItemStack.EMPTY);
                    var menu = (WarehouseMenu) fixture.player.containerMenu;
                    menu.broadcastChanges();
                    test.assertTrue(menu.change(fixture.player, menu.view().revision(), 0, Optional.of(collector.getUUID())),
                            "Assign a second hauler to collect goods independently");
                    var start = Vec3.atBottomCenterOf(stopWaypoint(fixture.forge, preferred));
                    supplier.snapTo(start.add(0, 0, 0.12));
                    collector.snapTo(start.add(0, 0, -0.12));
                    test.onEachTick(() -> {
                        if (unloading[0] == null && fixture.forge.inventory().countItem(Items.RAW_COPPER) > 0) {
                            unloading[0] = supplier.position();
                        }
                        if (unloading[1] == null && fixture.forge.goodsCount() == 0) {
                            unloading[1] = collector.position();
                        }
                    });
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(unloading[0] != null && unloading[1] != null, "Both handoffs finish");
                    var side = fixture.forge.plot().facing().getClockWise();
                    var difference = unloading[0].subtract(unloading[1]);
                    test.assertTrue(Math.abs(difference.x * side.getStepX() + difference.z * side.getStepZ()) > 0.35,
                            "Pickup and restocking use opposite sides of the Forge");
                    test.assertTrue(second != null, "The second Warehouse is registered");
                })
                .thenWaitUntil(() -> test.assertValueEqual(second.inventory().countItem(Items.GOLD_INGOT), 12,
                        "The finished load arrives at the second Warehouse exactly once"))
                .thenSucceed();
    }

    static void collectGoodsFromBothForges(GameTestHelper test) {
        var fixture = new Fixture(test);
        var secondPos = MINE.east(5).north(3);
        place(test, fixture.player, secondPos, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var second = facility(test, secondPos);
        var secondWorker = recruit(test, fixture.player, STATUE.south());
        var hauler = recruit(test, fixture.player, STATUE.south(2));
        fixture.warehouse.inventory().clearContent();
        fixture.staffForge();
        test.assertTrue(fixture.data.assign(second, secondWorker.getUUID()), "Staff the second Forge");
        test.assertTrue(fixture.data.storeGoods(test.getLevel(), fixture.metallurgist.getUUID(), fixture.forge,
                new ItemStack(Items.COPPER_INGOT), 24), "The nearby Forge has goods waiting");
        test.assertTrue(fixture.data.storeGoods(test.getLevel(), secondWorker.getUUID(), second,
                new ItemStack(Items.GOLD_INGOT), 64), "The farther Forge has a full Goods buffer");
        fixture.staffWarehouse(hauler, true);
        var nearEntrance = ProducerWork.entrance(fixture.forge);
        var farEntrance = ProducerWork.entrance(second);
        hauler.snapTo(Vec3.atBottomCenterOf(nearEntrance));
        test.assertTrue(hauler.distanceToSqr(Vec3.atBottomCenterOf(nearEntrance))
                < hauler.distanceToSqr(Vec3.atBottomCenterOf(farEntrance)), "Distance alone favours the nearby Forge");

        var level = test.getLevel();
        var preferred = ProducerWork.transferPoint(level, hauler, second);
        test.assertTrue(preferred != null, "The unobstructed Forge has a handoff");
        var blockedSide = stopWaypoint(second, preferred);
        level.setBlockAndUpdate(blockedSide, Blocks.CHEST.defaultBlockState());
        var alternate = ProducerWork.transferPoint(level, hauler, second);
        test.assertTrue(alternate != null && !alternate.equals(preferred), "A chest blocks the preferred side and leaves the other usable");

        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(second.goodsCount() < 64, "The hauler frees room at the full Forge first");
                    assertForgeHandoff(test, hauler, second, alternate);
                    test.assertValueEqual(fixture.forge.goodsCount(), 24, "The nearby Forge is still waiting");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(fixture.forge.goodsCount() < 24, "The hauler also serves the nearby Forge");
                    assertForgeHandoff(test, hauler, fixture.forge, ProducerWork.transferPoint(level, hauler, fixture.forge));
                })
                .thenSucceed();
    }

    private static BlockPos stopWaypoint(ColoniesData.Facility forge, Vec3 stop) {
        var entrance = ProducerWork.entrance(forge);
        return switch (forge.plot().facing().getAxis()) {
            case X -> BlockPos.containing(entrance.getX(), stop.y, stop.z);
            case Z -> BlockPos.containing(stop.x, stop.y, entrance.getZ());
            default -> throw new IllegalStateException("The Forge faces horizontally");
        };
    }

    private static void assertForgeHandoff(GameTestHelper test, MiniatureGolem hauler, ColoniesData.Facility forge, Vec3 stop) {
        test.assertTrue(stop != null && hauler.distanceToSqr(stop) <= 0.06 * 0.06,
                "The hauler reaches the chosen stop before collecting");
        var plot = forge.plot();
        var layout = forge.kind().layout(plot.compact());
        var doorway = Vec3.atLowerCornerOf(plot.origin()).add(layout.position(5, 1, 0, forge.kind().rotation(plot.facing())));
        var side = plot.facing().getClockWise();
        var away = hauler.position().subtract(doorway);
        double lateralClearance = Math.abs(away.x * side.getStepX() + away.z * side.getStepZ());
        test.assertTrue(lateralClearance >= 1.5 * hauler.getBbWidth(), "The handoff leaves the entrance lane clear");
    }

    private static final class Fixture {
        private final GameTestHelper test;
        private final MenuPlayer player;
        private final ColoniesData data;
        private final ColoniesData.Facility forge;
        private final ColoniesData.Facility warehouse;
        private final MiniatureGolem metallurgist;

        private Fixture(GameTestHelper test) {
            this.test = test;
            var level = test.getLevel();
            player = new MenuPlayer(level, "ForgeSupplyOwner");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
            place(test, player, MINE, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
            place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
            data = ColoniesData.get(level);
            forge = facility(test, MINE);
            warehouse = facility(test, WAREHOUSE);
            metallurgist = recruit(test, player, STATUE);
            warehouse.inventory().setItem(0, new ItemStack(Items.RAW_COPPER, 2));
            warehouse.inventory().setItem(1, new ItemStack(Items.COAL));
        }

        private WorkplaceMenu forgeMenu() {
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
            use(test, player, MINE, ItemStack.EMPTY);
            var menu = (WorkplaceMenu) player.containerMenu;
            menu.broadcastChanges();
            return menu;
        }

        private void focus(net.minecraft.world.item.Item item) {
            forgeMenu();
            WorkplaceGameTests.focus(test, player, item);
        }

        private void staffForge() {
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
            action(test, player, forge, "assign", metallurgist.getUUID());
            metallurgist.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(forge)));
        }

        private void releaseForge() {
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
            action(test, player, forge, "release", null);
        }

        private void staffWarehouse(MiniatureGolem hauler, boolean assign) {
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(WAREHOUSE.north())));
            if (assign) {
                hauler.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
            }
            use(test, player, WAREHOUSE, ItemStack.EMPTY);
            var menu = (WarehouseMenu) player.containerMenu;
            menu.broadcastChanges();
            test.assertTrue(menu.change(player, menu.view().revision(), 0, assign ? Optional.of(hauler.getUUID()) : Optional.empty()),
                    "Change the assigned hauler");
        }
    }
}
