package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.FacilityMarker;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.MinerWork;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.WorkplaceToolWear;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.OptionalInt;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

final class WorkplaceGameTests {
    static final BlockPos HALL = new BlockPos(1, 1, 1);
    static final BlockPos MINE = new BlockPos(5, 1, 8);
    static final BlockPos WAREHOUSE = new BlockPos(9, 1, 10);
    private static final BlockPos MOVED_WAREHOUSE = new BlockPos(12, 1, 2);
    static final BlockPos STATUE = new BlockPos(4, 1, 8);
    private static final BlockPos FARM = new BlockPos(5, 1, 4);
    private static final BlockPos QUARRY = new BlockPos(5, 1, 4);
    private static final BlockPos LUMBERYARD = new BlockPos(5, 1, 10);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private WorkplaceGameTests() {
    }

    static void menus(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkMenus");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        use(test, player, HALL, ItemStack.EMPTY);
        test.assertTrue(player.containerMenu instanceof DetailsMenu details && details.kind() == DetailsMenu.Kind.TOWN_HALL,
                "Ringing the Town Hall opens the settlement summary");

        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
        use(test, player, MINE, ItemStack.EMPTY);
        var empty = (WorkplaceMenu) player.containerMenu;
        empty.broadcastChanges();
        test.assertTrue(empty.view().worker() == null && !empty.getSlot(0).hasItem()
                        && empty.view().outputs().stream().noneMatch(output -> output.usable()),
                "An empty Mine has no assigned worker or tool ready to harvest");
        use(test, player, MINE, new ItemStack(Items.STONE_PICKAXE));
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.getSlot(0).getItem().is(Items.STONE_PICKAXE), "Held-item interaction fills the equipment cell");
        test.assertValueEqual(menu.view().outputs().stream().map(output -> output.item()).toList(),
                java.util.List.of(Items.COAL, Items.RAW_COPPER), "Server supplies the Mine's actual outputs");
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var stranger = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ClockworkOther"));
        menu.clicked(0, 0, ContainerInput.PICKUP, stranger);
        test.assertTrue(mine.inventory().getItem(0).is(Items.STONE_PICKAXE), "Another player cannot act through this screen");
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        test.assertTrue(mine.inventory().getItem(0).isEmpty() && menu.getCarried().is(Items.STONE_PICKAXE),
                "Clicking the equipment slot picks up the installed tool");
        menu.setCarried(new ItemStack(Items.DIRT));
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        test.assertTrue(mine.inventory().getItem(0).isEmpty() && menu.getCarried().is(Items.DIRT), "The pickaxe slot rejects dirt");
        menu.setCarried(new ItemStack(Items.IRON_PICKAXE));
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        test.assertTrue(mine.inventory().getItem(0).is(Items.IRON_PICKAXE) && menu.getCarried().isEmpty(),
                "Clicking an empty slot installs the carried pickaxe");
        menu.getSlot(menu.slots.size() - 1).set(new ItemStack(Items.TNT, 4));
        menu.clicked(menu.slots.size() - 1, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(mine.inventory().getItem(1).getCount(), 4, "Shift-click sends TNT to its own supply slot");
        menu.clicked(1, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(player.getInventory().countItem(Items.TNT), 4, "Shift-click returns the TNT to player inventory");
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(MINE)), "The Mine can be packed while a screen is open");
        test.assertFalse(menu.stillValid(player), "Packing invalidates the open menu");
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        test.assertTrue(mine.inventory().getItem(0).is(Items.IRON_PICKAXE) && menu.getCarried().isEmpty(),
                "An invalidated screen cannot take items from the packed Mine");

        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        warehouse.inventory().setItem(0, new ItemStack(Items.COAL, 3));
        warehouse.inventory().setItem(1, new ItemStack(Items.RAW_COPPER, 2));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(WAREHOUSE.north())));
        use(test, player, WAREHOUSE, ItemStack.EMPTY);
        var storage = (WarehouseMenu) player.containerMenu;
        test.assertValueEqual(storage.slots.size(), 63, "Warehouse exposes 27 storage and 36 player slots");
        test.assertValueEqual(storage.getSlot(1).x - storage.getSlot(0).x, 18, "Storage slots use the artwork's pitch");
        storage.clicked(1, 0, ContainerInput.PICKUP, player);
        test.assertTrue(storage.getCarried().is(Items.RAW_COPPER) && warehouse.inventory().getItem(1).isEmpty(),
                "Clicking the second slot lifts exactly its copper stack");
        test.assertValueEqual(warehouse.inventory().countItem(Items.COAL), 3, "Clicking copper leaves its neighbour alone");
        storage.clicked(1, 0, ContainerInput.PICKUP, player);
        storage.clicked(0, 0, ContainerInput.QUICK_MOVE, player);
        test.assertTrue(warehouse.inventory().getItem(0).isEmpty(), "Shift-click removes coal from the storage slot");
        test.assertValueEqual(player.getInventory().countItem(Items.COAL), 3, "Shift-click transfers the real stack to player inventory");
        test.succeed();
    }

    static void workplaceMenuTerritory(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkMenuTerritory");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var mine = new BlockPos(11, 1, 8);
        var repair = new BlockPos(11, 1, 4);
        var buildings = List.of(mine, WAREHOUSE, repair);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, mine, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        place(test, player, repair, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));

        for (var building : buildings) {
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(building.north())));
            use(test, player, building, ItemStack.EMPTY);
            test.assertTrue(player.containerMenu != player.inventoryMenu && player.containerMenu.stillValid(player),
                    "A building inside the territory opens its menu at " + building);
            player.containerMenu = player.inventoryMenu;
        }

        var halls = TownHallData.get(level);
        var oldHall = halls.at(level, test.absolutePos(HALL));
        int territory = oldHall.territory();
        int eastEdge = territory - territory / 2 - 1;
        int newHallX = WAREHOUSE.getX() - eastEdge - TownHallPlot.footprint(true) / 2;
        var newHall = new BlockPos(newHallX, 1, HALL.getZ());
        for (var tile : TownHallPlot.tiles(test.absolutePos(newHall), true)) {
            level.setBlockAndUpdate(tile.below(), Blocks.STONE.defaultBlockState());
        }
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(HALL)), "Remove the original Town Hall");
        place(test, player, newHall, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var relocatedHall = halls.at(level, test.absolutePos(newHall));
        test.assertValueEqual(relocatedHall.id(), oldHall.id(), "The moved Hall keeps its colony identity");
        test.assertTrue(relocatedHall.contains(test.absolutePos(WAREHOUSE))
                        && !relocatedHall.contains(test.absolutePos(WAREHOUSE.east())),
                "The new territory clips the Warehouse footprint while keeping its origin inside");

        for (var building : buildings) {
            var target = test.absolutePos(building);
            player.snapTo(Vec3.atBottomCenterOf(target.north()));
            player.setItemInHand(HAND, ItemStack.EMPTY);
            var hit = new BlockHitResult(target.getCenter(), Direction.UP, target, false);
            test.assertFalse(player.gameMode.useItemOn(player, level, ItemStack.EMPTY, HAND, hit).consumesAction(),
                    "Clicking a building outside the territory is rejected at " + building);
            test.assertTrue(player.containerMenu == player.inventoryMenu,
                    "No menu is opened, even briefly, at " + building);
        }
        test.succeed();
    }

    static void mineTnt(GameTestHelper test) {
        pickaxeTnt(test, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
    }

    static void workerRoster(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkRoster");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        for (int i = 0; i < TownHallPlot.WORKER_CAPACITY; i++) {
            recruit(test, player, STATUE.south(i));
        }
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
        use(test, player, MINE, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        var view = menu.view();
        test.assertValueEqual(view.candidates().size(), TownHallPlot.WORKER_CAPACITY, "Show every eligible worker");
        var worker = view.candidates().getLast().id();
        test.assertTrue(menu.assignWorker(player, view.revision(), worker), "Assign the last worker by identity");
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        test.assertValueEqual(mine.worker(), worker, "The selected worker is assigned");
        test.assertFalse(menu.assignWorker(player, view.revision(), view.candidates().getFirst().id()),
                "An outdated roster cannot replace the assignment");
        test.succeed();
    }

    static void quarryTnt(GameTestHelper test) {
        pickaxeTnt(test, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
    }

    private static void pickaxeTnt(GameTestHelper test, BlockPos site, ItemStack building) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkTnt");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, site, building);
        var workplace = FacilityBlock.find(level, test.absolutePos(site), test.getBlockState(site));
        boolean quarry = workplace.kind() == FacilityKind.QUARRY;
        var worker = recruit(test, player, STATUE);
        var workerId = worker.getUUID();
        worker.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(workplace)));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(site.north())));
        use(test, player, site, new ItemStack(Items.TNT, 2));
        action(test, player, workplace, site, "assign", workerId);
        var data = ColoniesData.get(level);

        test.startSequence()
                .thenExecuteAfter(75, () -> {
                    test.assertValueEqual(workplace.goodsCount(), 0, "TNT cannot produce goods without a pickaxe");
                    test.assertValueEqual(workplace.inventory().getItem(1).getCount(), 2, "A failed work check consumes no TNT");
                    action(test, player, workplace, site, "release", null);
                    use(test, player, site, new ItemStack(Items.IRON_PICKAXE));
                    action(test, player, workplace, site, "assign", workerId);
                })
                .thenWaitUntil(() -> test.assertTrue(workplace.boostRemaining() > 0, "Productive work charges one TNT"))
                .thenExecute(() -> {
                    var menu = (WorkplaceMenu) player.containerMenu;
                    menu.clicked(1, 0, ContainerInput.PICKUP, player);
                    test.assertValueEqual(menu.getCarried().getCount(), 1, "The unused TNT can be retrieved");
                })
                .thenWaitUntil(() -> test.assertTrue(workplace.goodsCount() > 0, "Paid active time still accelerates the round"))
                .thenExecute(() -> {
                    var goods = workplace.goodsContents().getFirst();
                    test.assertTrue(quarry ? goods.is(Items.COBBLESTONE) : goods.is(Items.COAL) || goods.is(Items.RAW_COPPER),
                            "The mixed workplace produces a starter material");
                    var menu = (WorkplaceMenu) player.containerMenu;
                    menu.setCarried(ItemStack.EMPTY);
                    menu.broadcastChanges();
                    test.assertTrue(menu.takeGoods(player, menu.goods().revision(), 0), "Take the goods from the first cycle");
                    action(test, player, workplace, site, "release", null);
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(site.north())));
                    worker.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(workplace)));
                    use(test, player, site, new ItemStack(Items.TNT, 2));
                    action(test, player, workplace, site, "assign", workerId);
                    if (quarry) {
                        focus(test, player, Items.SAND);
                    }
                })
                .thenWaitUntil(() -> test.assertTrue(worker.getState() != CopperGolemState.IDLE
                                && FacilityBlock.find(level, worker.blockPosition(), level.getBlockState(worker.blockPosition())) == workplace,
                        "The golem re-enters to start its boosted cycle"))
                .thenExecuteAfter(75, () -> {
                    test.assertValueEqual(workplace.inventory().getItem(1).getCount(), 2, "Reassignment keeps the paid reserve");
                    var pickaxe = workplace.inventory().getItem(0);
                    test.assertValueEqual(pickaxe.getDamageValue(), 0, "Two loads do not wear the pickaxe");
                    test.assertValueEqual(WorkplaceToolWear.cyclesUntilWear(pickaxe), 3, "Both loads advance the same pickaxe's count");
                    if (quarry) {
                        test.assertTrue(workplace.goodsContents().stream().anyMatch(stack -> stack.is(Items.SAND)), "A focused Quarry produces the selected material");
                    }
                })
                .thenSucceed();
    }

    private static ColoniesData.Facility addWarehouse(GameTestHelper test, ServerPlayer player) {
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        return FacilityBlock.find(test.getLevel(), test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
    }

    static void visibleActivity(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkActivity");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, LUMBERYARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var warehouse = addWarehouse(test, player);
        var data = ColoniesData.get(level);
        var mineMarker = (FacilityMarker) level.getBlockEntity(test.absolutePos(MINE));
        var farmMarker = (FacilityMarker) level.getBlockEntity(test.absolutePos(FARM));
        var yardMarker = (FacilityMarker) level.getBlockEntity(test.absolutePos(LUMBERYARD));
        var warehouseMarker = (FacilityMarker) level.getBlockEntity(warehouse.plot().origin());
        var mine = data.facility(mineMarker.facility());
        var farm = data.facility(farmMarker.facility());
        var yard = data.facility(yardMarker.facility());
        var miner = recruit(test, player, new BlockPos(5, 1, 7));
        var farmer = recruit(test, player, new BlockPos(6, 1, 3));
        var logger = recruit(test, player, new BlockPos(6, 1, 9));
        var pickaxe = new ItemStack(Items.IRON_PICKAXE);
        pickaxe.setDamageValue(pickaxe.getMaxDamage() - 1);
        primeWear(level, miner, pickaxe, 4);
        mine.inventory().setItem(0, pickaxe);
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        yard.inventory().setItem(0, new ItemStack(Items.OAK_SAPLING));
        stockGrowerTool(farm);
        stockGrowerTool(yard);
        test.assertTrue(data.assign(mine, miner.getUUID()) && data.assign(farm, farmer.getUUID())
                && data.assign(yard, logger.getUUID()), "Assign the three visible workers");

        var farmPlot = farm.plot();
        var farmLayout = farm.kind().layout(farmPlot.compact());
        var farmRotation = farm.kind().rotation(farmPlot.facing());
        var farmOrigin = Vec3.atLowerCornerOf(farmPlot.origin());
        var middle = farmOrigin.add(farmLayout.position(5, 1, 5.5, farmRotation));
        var far = farmOrigin.add(farmLayout.position(5, 1, 9.5, farmRotation));
        var across = farmOrigin.add(farmLayout.position(6, 1, 5.5, farmRotation)).subtract(middle).normalize();
        var yardPlot = yard.plot();
        var yardLayout = yard.kind().layout(yardPlot.compact());
        var yardRotation = yard.kind().rotation(yardPlot.facing());
        var yardOrigin = Vec3.atLowerCornerOf(yardPlot.origin());
        var oldLogStop = BlockPos.containing(yardOrigin.add(yardLayout.position(-1.85, 1, 2.75, yardRotation)));
        level.setBlockAndUpdate(oldLogStop, Blocks.STONE.defaultBlockState());
        var frontTree = yardOrigin.add(yardLayout.position(8.5, 1, 2.5, yardRotation));
        test.onEachTick(() -> test.assertTrue(miner.workWarning().isEmpty(),
                "The miner should not report an obstruction while leaving for a clear Warehouse"));
        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(mineMarker.active(), "The Mine lights up when the miner works");
                    test.assertValueEqual(miner.blockPosition(), mine.plot().origin(), "The miner actually enters the Mine");
                    test.assertValueEqual(miner.getState(), CopperGolemState.GETTING_NO_ITEM, "The miner uses the vanilla hand animation");
                    test.assertValueEqual(ProducerWork.batchProgress(level, miner), OptionalInt.of(0),
                            "A new delivery batch starts at zero percent");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(yardMarker.active() && logger.getState() != CopperGolemState.IDLE,
                            "The logger works even when a block obstructs the log pile");
                    var toTree = frontTree.subtract(logger.position());
                    test.assertTrue(FacilityBlock.find(level, logger.blockPosition(), level.getBlockState(logger.blockPosition())) == yard
                                    && toTree.horizontalDistanceSqr() < 0.31 * 0.31 && logger.getLookAngle().dot(toTree.normalize()) > 0.8,
                            "The logger stands inside the Lumberyard and faces the front tree");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(warehouseMarker.getUpdateTag(level.registryAccess()).getIntOr("open_chests", 0) != 0,
                            "A Warehouse chest opens while the delivery is being handled");
                    test.assertTrue(warehouseMarker.active() && !mineMarker.active(), "Only the active stop is lit");
                    test.assertValueEqual(miner.getState(), CopperGolemState.DROPPING_ITEM, "The miner deposits with the vanilla hand animation");
                    test.assertTrue(miner.getZ() > warehouse.plot().origin().getZ() + 0.4, "The miner enters the Warehouse aisle");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(!warehouseMarker.active() && warehouseMarker.getUpdateTag(level.registryAccess()).getIntOr("open_chests", 0) == 0,
                            "The Warehouse turns off and closes after handling");
                    test.assertTrue(data.cargoCount(miner.getUUID()) == 0, "The visible delivery still moves the cargo exactly once");
                })
                .thenWaitUntil(() -> {
                    int count = farm.goodsCount();
                    int capacity = 12 + farmer.mechanicalTrait(level).bonus(net.sprocketgames.clockwork.core.golem.GolemBonus.CARGO);
                    test.assertTrue(count > 0 && ProducerWork.batchProgress(level, farmer).orElse(-1) == count * 100 / capacity,
                            "Jade progress follows stored goods and actual batch capacity");
                })
                .thenWaitUntil(() -> test.assertTrue(farmMarker.active() && farmer.position().distanceToSqr(middle) < 0.0025
                                && farmer.getLookAngle().dot(across) < -0.8 && farmer.getState() != CopperGolemState.IDLE,
                        "The farmer tends the first bed from the middle aisle"))
                .thenWaitUntil(() -> test.assertTrue(farmMarker.active() && farmer.position().distanceToSqr(middle) < 0.0025
                                && farmer.getLookAngle().dot(across) > 0.8 && farmer.getState() != CopperGolemState.IDLE,
                        "The farmer turns to tend the opposite bed from the same stop"))
                .thenWaitUntil(() -> test.assertTrue(farmMarker.active() && farmer.position().distanceToSqr(far) < 0.0025
                                && farmer.getState() != CopperGolemState.IDLE,
                        "The farmer reaches the far crop section without walking past the beds"))
                .thenSucceed();
    }

    static void warehouseAisles(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkWarehouseAisles");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, LUMBERYARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var warehouse = addWarehouse(test, player);
        var data = ColoniesData.get(level);
        var marker = (FacilityMarker) level.getBlockEntity(warehouse.plot().origin());
        var buildings = List.of(MINE, FARM, LUMBERYARD);
        var workers = List.of(recruit(test, player, new BlockPos(5, 1, 7)),
                recruit(test, player, new BlockPos(6, 1, 3)), recruit(test, player, new BlockPos(6, 1, 9)));
        var loads = List.of(Items.COAL, Items.WHEAT, Items.OAK_LOG);
        var outside = MinerWork.entrance(warehouse);
        for (int i = 0; i < workers.size(); i++) {
            var pos = buildings.get(i);
            var source = FacilityBlock.find(level, test.absolutePos(pos), test.getBlockState(pos));
            var worker = workers.get(i);
            worker.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(source)));
            test.assertTrue(data.assign(source, worker.getUUID()), "Staff each producer");
        }

        test.startSequence()
                .thenExecuteAfter(10, () -> {
                    test.assertFalse(marker.active(), "An idle Warehouse stays dark");
                    for (int i = 0; i < workers.size(); i++) {
                        var worker = workers.get(i);
                        test.assertValueEqual(worker.getState(), CopperGolemState.IDLE, "Assignment alone does not animate workers");
                        test.assertTrue(data.produce(level, worker.getUUID(), new ItemStack(loads.get(i), 12)), "Stage the next delivery");
                    }
                })
                .thenWaitUntil(() -> test.assertTrue(workers.stream().allMatch(worker -> outside.equals(worker.getNavigation().getTargetPos())),
                        "All three carriers route to the Warehouse"))
                .thenExecute(() -> {
                    // Bring three real deliveries to the entrance together, staggered by a few walking ticks.
                    var entry = Vec3.atBottomCenterOf(outside);
                    workers.get(0).snapTo(entry.add(-0.17, 0, 0.12));
                    workers.get(1).snapTo(entry.add(-0.64, 0, -0.27));
                    workers.get(2).snapTo(entry.add(0.15, 0, -0.16));
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(marker.getUpdateTag(level.registryAccess()).getIntOr("open_chests", 0), 3,
                            "Both Warehouse lanes can animate their own chest");
                    test.assertValueEqual(workers.stream().filter(worker -> FacilityBlock.find(level, worker.blockPosition(),
                            level.getBlockState(worker.blockPosition())) == warehouse).count(), 2L,
                            "Two golems fit inside while the third stays outside");
                })
                .thenWaitUntil(() -> {
                    int open = marker.getUpdateTag(level.registryAccess()).getIntOr("open_chests", 0);
                    test.assertTrue(Integer.bitCount(open) == 1 && marker.active(),
                            "The shared lights stay on after one chest finishes");
                    test.assertTrue(workers.stream().anyMatch(worker -> data.cargoCount(worker.getUUID()) == 0),
                            "At least one golem completed delivery");
                    test.assertTrue(workers.stream().anyMatch(worker -> worker.getState() == CopperGolemState.DROPPING_ITEM
                            && data.cargoCount(worker.getUUID()) > 0), "Another golem is still actively depositing");
                })
                .thenWaitUntil(() -> {
                    for (var load : loads) {
                        test.assertValueEqual(warehouse.inventory().countItem(load), 12, "Each load reached the Warehouse exactly once");
                    }
                    test.assertFalse(marker.active(), "The Warehouse goes dark when every carrier finishes");
                    test.assertTrue(workers.stream().allMatch(worker -> worker.getState() == CopperGolemState.IDLE),
                            "Work animations stop once cargo is delivered");
                })
                .thenSucceed();
    }

    static void warehousePerchedCarrier(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkPerchedCarrier");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        player.setYRot(Direction.NORTH.toYRot());
        var warehouse = addWarehouse(test, player);
        var data = ColoniesData.get(level);
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var farm = FacilityBlock.find(level, test.absolutePos(FARM), test.getBlockState(FARM));
        var perched = recruit(test, player, new BlockPos(5, 1, 7));
        var following = recruit(test, player, new BlockPos(6, 1, 3));
        perched.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(mine)));
        following.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(farm)));
        test.assertTrue(data.assign(mine, perched.getUUID()), "Assign the first carrier");
        test.assertTrue(data.assign(farm, following.getUUID()), "Assign the second carrier");
        var entry = MinerWork.entrance(warehouse);
        var plot = warehouse.plot();
        var position = warehouse.kind().layout(plot.compact()).position(8.49, 3.875, 3.1775,
                warehouse.kind().rotation(plot.facing()));
        var chest = Vec3.atLowerCornerOf(plot.origin()).add(position);
        var layout = warehouse.kind().layout(plot.compact());
        var rotation = warehouse.kind().rotation(plot.facing());
        double rearZ = (layout.footprintDepth() - layout.insetZ() + 0.5) / net.sprocketgames.clockwork.core.building.CenteredMiniature.SCALE;
        var rearChest = BlockPos.containing(Vec3.atLowerCornerOf(plot.origin()).add(layout.position(11, 1, rearZ, rotation)));
        level.setBlockAndUpdate(rearChest, Blocks.CHEST.defaultBlockState());
        var rearChestTop = Vec3.atBottomCenterOf(rearChest).add(0, 14.0 / 16.0, 0);
        test.assertFalse(perched.canApproachWaypoint(rearChest.above()), "The chest top cannot be a Warehouse route waypoint");
        test.startSequence()
                .thenExecuteAfter(10, () -> {
                    test.assertTrue(data.produce(level, perched.getUUID(), new ItemStack(Items.COAL, 12)), "Load the first carrier");
                    test.assertTrue(data.produce(level, following.getUUID(), new ItemStack(Items.WHEAT, 12)), "Load the second carrier");
                })
                .thenWaitUntil(() -> test.assertTrue(entry.equals(perched.getNavigation().getTargetPos())
                        && entry.equals(following.getNavigation().getTargetPos()), "Both carriers are delivering"))
                .thenExecute(() -> {
                    // Reproduce the position of the carrier that was saved on Warehouse furniture.
                    perched.getNavigation().stop();
                    perched.snapTo(chest);
                    following.getNavigation().stop();
                    following.snapTo(rearChestTop);
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(warehouse.inventory().countItem(Items.COAL), 12, "The perched carrier delivers its entire load");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.WHEAT), 12, "The carrier behind the Warehouse gets off the chest and delivers");
                    test.assertValueEqual(data.cargoCount(perched.getUUID()) + data.cargoCount(following.getUUID()), 0,
                            "Both carriers have deposited all of their cargo");
                    test.assertTrue(perched.getY() < plot.origin().getY() + 0.08, "The perched carrier got back down to the floor");
                })
                .thenSucceed();
    }

    static void warehouseRearExit(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkWarehouseRearExit");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        player.setYRot(Direction.NORTH.toYRot());
        var warehouse = addWarehouse(test, player);
        var plot = warehouse.plot();
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var worker = recruit(test, player, new BlockPos(5, 1, 7));
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(mine, worker.getUUID()), "Assign the miner before it returns to work");

        // As on reload, the miner starts at the back of the aisle without an active Warehouse visit.
        var rearAisle = warehouse.kind().layout(plot.compact()).position(11.1, 1, 10.3,
                warehouse.kind().rotation(plot.facing()));
        worker.snapTo(Vec3.atLowerCornerOf(plot.origin()).add(rearAisle));
        var warehouseFront = MinerWork.entrance(warehouse);
        var mineEntrance = Vec3.atBottomCenterOf(MinerWork.entrance(mine));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(worker.distanceToSqr(Vec3.atBottomCenterOf(warehouseFront)) < 0.25,
                        "The miner leaves by the front aisle"))
                .thenWaitUntil(() -> test.assertTrue(worker.distanceToSqr(mineEntrance) < 0.64,
                        "The miner walks back to its assigned Mine"))
                .thenSucceed();
    }

    static void workplaceGoods(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkGoods");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = PhaseFiveGameTests.facility(test, QUARRY);
        quarry.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        quarry.inventory().setItem(1, new ItemStack(Items.TNT, 8));
        var worker = recruit(test, player, QUARRY.north(), MechanicalTrait.NIMBLE_MECHANISMS);
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(quarry, worker.getUUID()), "Staff the Quarry");
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(quarry.goodsCount(), 64, "The Quarry fills its 64-item Goods buffer"))
                .thenExecute(() -> {
                    test.assertTrue(quarry.goodsContents().size() > 4, "Goods supports more types than a golem can carry");
                    test.assertValueEqual(data.cargoCount(worker.getUUID()), 0, "The Quarry owns the finished goods");
                    worker.setMaintenance(level, 0, 100);
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(QUARRY.north())));
                    use(test, player, QUARRY, ItemStack.EMPTY);
                    var menu = (WorkplaceMenu) player.containerMenu;
                    menu.broadcastChanges();
                    var goods = menu.goods();
                    var stack = goods.stacks().getFirst();
                    test.assertTrue(goods.blocked(), "The menu reports a full buffer");
                    menu.setCarried(new ItemStack(Items.STICK));
                    test.assertFalse(menu.takeGoods(player, goods.revision(), 0), "Clicking with a carried item cannot insert into Goods");
                    test.assertValueEqual(quarry.goodsCount(), 64, "The rejected click leaves the buffer unchanged");
                    menu.setCarried(ItemStack.EMPTY);
                    test.assertTrue(menu.takeGoods(player, goods.revision(), 0), "The player can take a stack");
                    test.assertValueEqual(player.getInventory().countItem(stack.getItem()), stack.getCount(), "The player receives the stack");
                    test.assertValueEqual(quarry.goodsCount(), 64 - stack.getCount(), "The selected stack is deducted from Goods");
                    test.assertFalse(menu.takeGoods(player, goods.revision(), 0), "A stale click cannot take a different stack");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var restored = ColoniesData.get(disk).facility(quarry.id());
                        test.assertValueEqual(restored.goodsCount(), quarry.goodsCount(), "The remaining goods survive reload");
                        test.assertValueEqual(restored.goodsContents().stream().map(ItemStack::getItem).toList(),
                                quarry.goodsContents().stream().map(ItemStack::getItem).toList(), "The mixture survives reload");
                    }
                    player.closeContainer();
                    var warehouse = addWarehouse(test, player);
                    var hauler = recruit(test, player, WAREHOUSE.north());
                    hauler.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(WAREHOUSE.north())));
                    use(test, player, WAREHOUSE, ItemStack.EMPTY);
                    var stockMenu = (WarehouseMenu) player.containerMenu;
                    stockMenu.broadcastChanges();
                    test.assertTrue(stockMenu.change(player, stockMenu.view().revision(), 0, Optional.of(hauler.getUUID())), "Assign a hauler");
                })
                .thenWaitUntil(() -> test.assertTrue(PhaseFiveGameTests.facility(test, WAREHOUSE).inventory().countItem(Items.STONE) > 0,
                        "The hauler delivers from the buffer while the producer is broken"))
                .thenSucceed();
    }

    static void delivery(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkWorkplaces");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        test.assertTrue(mine != null && warehouse != null, "Both buildings must register");
        test.assertFalse(test.getBlockState(MINE).getCollisionShape(level, test.absolutePos(MINE)).isEmpty(),
                "The miniature Mine has solid walls");
        test.assertFalse(test.getBlockState(WAREHOUSE).getCollisionShape(level, test.absolutePos(WAREHOUSE)).isEmpty(),
                "The miniature Warehouse has solid shelving");
        var data = ColoniesData.get(level);

        var worker = recruit(test, player, STATUE, MechanicalTrait.SMOOTH_GEARS);
        var workerId = worker.getUUID();
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north(2))));
        var tool = new ItemStack(Items.STONE_PICKAXE);
        tool.setDamageValue(tool.getMaxDamage() - 1);
        primeWear(level, worker, tool, 4);
        use(test, player, MINE, tool);
        action(test, player, mine, "assign", workerId);
        focus(test, player, Items.COAL);
        test.assertValueEqual(mine.worker(), workerId, "Worker assigned from the Mine interface");
        assertMiningXp(test, player, worker, 0);

        for (int slot = 0; slot < warehouse.inventory().getContainerSize(); slot++) {
            warehouse.inventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(mine.goodsContents().stream().anyMatch(stack -> stack.is(Items.COAL)), "The Mine stores its first output"))
                .thenExecute(() -> {
                    assertMiningXp(test, player, worker, 1);
                    test.assertTrue(worker.distanceToSqr(Vec3.atBottomCenterOf(MinerWork.entrance(mine))) <= 1,
                            "The miner stays at the Mine while storage is full");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.COAL), 0, "Full storage receives nothing");
                    warehouse.inventory().setItem(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.COAL), 1, "Miner physically delivers coal"))
                .thenExecute(() -> {
                    test.assertTrue(FacilityBlock.find(level, worker.blockPosition(), level.getBlockState(worker.blockPosition())) == warehouse,
                            "Delivery happens inside the Warehouse");
                    test.assertTrue(data.cargo(workerId).isEmpty(), "Delivered item leaves the golem");
                    action(test, player, mine, "release", null);
                    test.assertTrue(mine.worker() == null, "The workplace can release its miner");
                    var corner = test.absolutePos(WAREHOUSE);
                    test.assertTrue(player.gameMode.destroyBlock(corner), "Pack the Warehouse for relocation");
                    var crates = level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(2),
                            drop -> drop.getItem().is(ColoniesContent.WAREHOUSE_ITEM.get()));
                    test.assertValueEqual(crates.size(), 1, "Exactly one packed Warehouse");
                    var packed = crates.getFirst().getItem().copy();
                    crates.getFirst().discard();
                    var staleCopy = packed.copy();
                    place(test, player, MOVED_WAREHOUSE, packed);
                    var moved = FacilityBlock.find(level, test.absolutePos(MOVED_WAREHOUSE), test.getBlockState(MOVED_WAREHOUSE));
                    test.assertTrue(moved == warehouse, "Relocation preserves Warehouse identity");
                    test.assertValueEqual(moved.inventory().countItem(Items.COAL), 1, "Relocation preserves stored items");
                    player.setItemInHand(HAND, staleCopy);
                    var oldFloor = test.absolutePos(WAREHOUSE.below());
                    test.assertFalse(player.gameMode.useItemOn(player, level, staleCopy, HAND,
                            new BlockHitResult(oldFloor.getCenter(), Direction.UP, oldFloor, false)).consumesAction(),
                            "A copied Warehouse cannot duplicate its inventory");

                    var capability = level.getCapability(Capabilities.Item.BLOCK, test.absolutePos(MOVED_WAREHOUSE), Direction.UP);
                    test.assertTrue(capability != null, "Warehouse exposes automation extraction");
                    try (var transaction = Transaction.openRoot()) {
                        test.assertValueEqual(capability.extract(0, ItemResource.of(Items.COAL), 1, transaction), 1, "Coal extraction");
                    }
                    test.assertValueEqual(moved.inventory().countItem(Items.COAL), 1, "An aborted transfer must preserve coal");
                    try (var transaction = Transaction.openRoot()) {
                        test.assertValueEqual(capability.insert(ItemResource.of(Items.IRON_INGOT), 1, transaction), 0, "External insertion is disabled");
                        test.assertValueEqual(capability.extract(0, ItemResource.of(Items.COAL), 1, transaction), 1, "Committed coal extraction");
                        transaction.commit();
                    }
                    test.assertValueEqual(moved.inventory().countItem(Items.COAL), 0, "Committed transfer removes coal");
                    var replacement = new ItemStack(Items.STONE_PICKAXE);
                    replacement.setDamageValue(replacement.getMaxDamage() - 1);
                    primeWear(level, worker, replacement, 4);
                    use(test, player, MINE, replacement);
                    action(test, player, mine, "assign", workerId);
                    focus(test, player, Items.RAW_COPPER);
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(data.cargo(workerId).is(Items.RAW_COPPER), "Miner must carry copper");
                    test.assertTrue(worker.distanceToSqr(Vec3.atBottomCenterOf(MinerWork.entrance(mine))) > 1,
                            "Miner must start travelling to the relocated Warehouse");
                })
                .thenExecute(() -> level.setBlockAndUpdate(MinerWork.entrance(warehouse), Blocks.STONE.defaultBlockState()))
                .thenWaitUntil(() -> {
                    test.assertTrue(worker.distanceToSqr(Vec3.atBottomCenterOf(MinerWork.entrance(mine))) <= 1,
                            "Miner must return to the Mine when the Warehouse entrance is blocked");
                    test.assertTrue(data.cargo(workerId).is(Items.RAW_COPPER), "Miner must retain cargo when returning");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.RAW_COPPER), 0, "Blocked delivery must not teleport cargo");
                })
                .thenExecute(() -> level.setBlockAndUpdate(MinerWork.entrance(warehouse), Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.RAW_COPPER), 1, "Mine delivers to the relocated Warehouse"))
                .thenExecute(() -> {
                    assertMiningXp(test, player, worker, 2);
                    test.assertTrue(mine.inventory().getItem(0).isEmpty(), "Second delivery breaks the worn tool");
                    test.assertTrue(data.cargo(workerId).isEmpty(), "No phantom cargo after tool break");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var restored = ColoniesData.get(disk);
                        test.assertValueEqual(restored.facility(warehouse.id()).inventory().countItem(Items.RAW_COPPER), 1, "Delivered copper survives disk reload");
                        test.assertValueEqual(restored.assignment(workerId).id(), mine.id(), "Assignment survives disk reload");
                        test.assertTrue(restored.cargo(workerId).isEmpty(), "Reload cannot duplicate delivered cargo");
                    }
                })
                .thenSucceed();
    }

    static void assertMiningXp(GameTestHelper test, ServerPlayer player, MiniatureGolem miner, int xp) {
        player.setItemInHand(HAND, ItemStack.EMPTY);
        miner.interact(player, HAND, Vec3.ZERO);
        test.assertTrue(player.containerMenu instanceof DetailsMenu, "The golem opens a read-only profile");
        var profile = (DetailsMenu) player.containerMenu;
        if (xp == 0) {
            test.assertValueEqual(profile.skills().stream().map(skill -> skill.id().getPath()).toList(),
                    java.util.List.of("mine", "farm", "forge", "hauling", "husbandry", "lumberyard", "quarry"), "An unused profile shows all professions");
            test.assertTrue(profile.skills().stream().allMatch(skill -> skill.experience() == 0 && skill.level() == 1),
                    "Untrained professions start at Level 1 and 0 XP");
        }
        long matches = profile.skills().stream()
                .filter(skill -> skill.id().equals(ClockworkColonies.id("mine")) && skill.experience() == xp).count();
        test.assertValueEqual(matches, 1L, "The miner profile shows exactly one entry for " + xp + " mining XP");
    }

    static void growers(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkGrowers");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, LUMBERYARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var farm = FacilityBlock.find(level, test.absolutePos(FARM), test.getBlockState(FARM));
        var yard = FacilityBlock.find(level, test.absolutePos(LUMBERYARD), test.getBlockState(LUMBERYARD));
        var store = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        test.assertTrue(farm != null && yard != null && store != null, "The growers and Warehouse must register");

        var farmer = recruit(test, player, new BlockPos(6, 1, 3));
        var logger = recruit(test, player, new BlockPos(6, 1, 9));
        var carrots = new ItemStack(Items.CARROT, 3);
        use(test, player, FARM, carrots);
        test.assertValueEqual(carrots.getCount(), 2, "Supply one reusable carrot");
        var boneMeal = new ItemStack(Items.BONE_MEAL);
        use(test, player, FARM, boneMeal);
        test.assertTrue(boneMeal.isEmpty(), "Store the bone meal at the Farm");
        use(test, player, LUMBERYARD, new ItemStack(Items.SPRUCE_SAPLING));
        var treeBoost = new ItemStack(Items.BONE_MEAL);
        use(test, player, LUMBERYARD, treeBoost);
        test.assertTrue(treeBoost.isEmpty() && yard.inventory().getItem(2).is(Items.BONE_MEAL),
                "The Lumberyard accepts bone meal in its dedicated slot");
        var data = ColoniesData.get(level);
        var marker = (FacilityMarker) level.getBlockEntity(test.absolutePos(FARM));

        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(farm.growth(), 0, "An unstaffed plot stays newly planted");
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(FARM.north())));
                    action(test, player, farm, FARM, "assign", farmer.getUUID());
                    test.assertFalse(data.assign(farm, logger.getUUID()), "The first Farm admits only one worker");
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(LUMBERYARD.north())));
                    action(test, player, yard, LUMBERYARD, "assign", logger.getUUID());
                    test.assertValueEqual(data.assignment(farmer.getUUID()), farm, "Assign the farmer");
                    test.assertValueEqual(data.assignment(logger.getUUID()), yard, "Assign the lumberjack");
                })
                .thenExecuteAfter(50, () -> {
                    test.assertValueEqual(farm.growth(), 0, "The staffed Farm waits for a hoe");
                    test.assertValueEqual(yard.growth(), 0, "The staffed Lumberyard waits for an axe");
                    test.assertValueEqual(farm.boostRemaining(), 0, "Missing tools do not spend bone meal");
                    var yardMenu = (WorkplaceMenu) player.containerMenu;
                    var axeSlot = yardMenu.getSlot(yard.kind().growerToolSlot());
                    test.assertValueEqual(axeSlot.x, net.sprocketgames.clockwork.colonies.ProducerLayout.PRIMARY_X, "The axe is the leftmost slot");
                    test.assertTrue(axeSlot.x < yardMenu.getSlot(0).x, "The sapling sits to the right of the axe");
                    test.assertFalse(axeSlot.mayPlace(new ItemStack(Items.IRON_HOE)), "The axe slot rejects a hoe");
                    var axe = new ItemStack(Items.IRON_AXE);
                    use(test, player, LUMBERYARD, axe);
                    test.assertTrue(axe.isEmpty(), "Right-click stocks the axe");
                    focus(test, player, Items.SPRUCE_LOG);

                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(FARM.north())));
                    var hoe = new ItemStack(Items.IRON_HOE);
                    use(test, player, FARM, hoe);
                    var farmMenu = (WorkplaceMenu) player.containerMenu;
                    var hoeSlot = farmMenu.getSlot(farm.kind().growerToolSlot());
                    test.assertFalse(hoeSlot.mayPlace(new ItemStack(Items.IRON_PICKAXE)), "The hoe slot rejects a pickaxe");
                    test.assertTrue(hoe.isEmpty() && hoeSlot.x < farmMenu.getSlot(0).x, "The hoe stocks to the left of the crop");
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(farm.growth(), 2, "One dose of bone meal advances growth by an extra stage");
                    test.assertTrue(farm.inventory().getItem(1).isEmpty(), "Acceleration uses up its bone meal");
                    var packetTag = marker.getUpdateTag(level.registryAccess());
                    test.assertValueEqual(packetTag.getStringOr("planting_input", ""), "minecraft:carrot", "Clients see the selected crop");
                    test.assertValueEqual(packetTag.getIntOr("growth", -1), 2, "Clients see authoritative growth");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(yard.growth() >= 2, "Tree growth has advanced");
                    test.assertTrue(yard.inventory().getItem(2).isEmpty(), "The Lumberyard consumes its bone meal");
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(farmer.professionExperience(level, ClockworkColonies.id("farm")), 1, "Harvest earns Farming XP");
                    test.assertValueEqual(logger.professionExperience(level, ClockworkColonies.id("lumberyard")), 1, "Harvest earns Lumberjacking XP");
                })
                .thenExecute(() -> {
                    test.assertTrue(farm.inventory().getItem(0).is(Items.CARROT), "The planting supply remains after harvest");
                    test.assertTrue(yard.inventory().getItem(0).is(Items.SPRUCE_SAPLING), "The sapling remains after harvest");
                    var hoe = farm.inventory().getItem(farm.kind().growerToolSlot());
                    var axe = yard.inventory().getItem(yard.kind().growerToolSlot());
                    test.assertTrue(hoe.getDamageValue() == 0 && WorkplaceToolWear.cyclesUntilWear(hoe) == 4, "The first Farm harvest only advances the wear count");
                    test.assertTrue(axe.getDamageValue() == 0 && WorkplaceToolWear.cyclesUntilWear(axe) == 4, "The first Lumberyard harvest only advances the wear count");
                    farm.inventory().setItem(0, ItemStack.EMPTY);
                    yard.inventory().setItem(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(store.inventory().countItem(Items.CARROT), 1, "The farmer delivers a carrot");
                    test.assertValueEqual(store.inventory().countItem(Items.SPRUCE_LOG), 1, "The lumberjack delivers a spruce log");
                })
                .thenExecute(() -> {
                    test.assertTrue(data.cargo(farmer.getUUID()).isEmpty() && data.cargo(logger.getUUID()).isEmpty(),
                            "Delivered cargo is removed from both golems");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var restored = ColoniesData.get(disk);
                        test.assertValueEqual(restored.facility(farm.id()).boostRemaining(), farm.boostRemaining(), "Unused bone meal time survives disk reload");
                        test.assertValueEqual(restored.facility(farm.id()).growth(), farm.growth(), "Farm growth survives reload");
                        test.assertValueEqual(restored.facility(store.id()).inventory().countItem(Items.SPRUCE_LOG), 1,
                                "Delivered logs survive reload");
                        test.assertValueEqual(restored.assignment(logger.getUUID()).id(), yard.id(), "Lumberyard assignment survives reload");
                    }
                    verifySkillAndStatue(test, player, logger, yard);
                })
                .thenSucceed();
    }

    static void farmFootprint(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkFarmPlot");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var farm = ColoniesContent.FARM.get();
        var spareStrip = FARM.east(2);
        test.setBlock(spareStrip, Blocks.STONE);
        player.setYRot(Direction.SOUTH.toYRot());
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        test.assertBlockPresent(farm, FARM.offset(1, 0, 1));
        test.assertBlockPresent(Blocks.STONE, spareStrip);

        var origin = test.absolutePos(FARM);
        var placed = FacilityBlock.find(level, origin, test.getBlockState(FARM));
        test.assertTrue(placed != null, "Compact Farm registers");
        var worker = recruit(test, player, FARM.north().east());
        use(test, player, FARM, new ItemStack(Items.WHEAT_SEEDS));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(FARM.north())));
        action(test, player, placed, FARM, "assign", worker.getUUID());
        var data = ColoniesData.get(level);
        test.assertTrue(data.produce(level, worker.getUUID(), new ItemStack(Items.WHEAT)), "The assigned farmer can carry a load");
        verifyPackedAssignmentMigration(test, placed, worker.getUUID());

        test.assertValueEqual(FacilityKind.FARM.layout.position(5, 1, 7, Rotation.NONE),
                new Vec3(1, 1.0 / 256, 1), "Captured Farm is centered in its 2x2 footprint");
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(FARM.offset(1, 0, 1))), "Pack an existing Farm from its corner");
        test.assertTrue(placed.worker() == null && data.assignment(worker.getUUID()) == null, "Packing immediately frees its worker");
        test.assertTrue(data.cargo(worker.getUUID()).is(Items.WHEAT), "The freed worker keeps its carried load");
        test.assertBlockPresent(Blocks.AIR, FARM);
        test.assertBlockPresent(Blocks.STONE, spareStrip);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(5),
                drop -> drop.getItem().is(ColoniesContent.FARM_ITEM.get()));
        test.assertValueEqual(drops.size(), 1, "Packing returns one Farm");
        var packed = drops.getFirst().getItem().copy();
        drops.getFirst().discard();

        var moved = new BlockPos(10, 1, 5);
        test.setBlock(moved.south(2), Blocks.STONE);
        player.setYRot(Direction.WEST.toYRot());
        place(test, player, moved, packed);
        test.assertBlockPresent(farm, moved.offset(1, 0, 1));
        test.assertBlockPresent(Blocks.STONE, moved.south(2));
        test.assertBlockProperty(moved, FacilityBlock.FACING, Direction.EAST);
        test.assertTrue(FacilityBlock.find(level, test.absolutePos(moved), test.getBlockState(moved)) == placed,
                "Relocation preserves the Farm identity");
        test.assertTrue(placed.worker() == null && placed.inventory().getItem(0).is(Items.WHEAT_SEEDS),
                "Relocation keeps the planting supply and leaves the workplace vacant");
        test.assertValueEqual(FacilityKind.FARM.layout.position(5, 1, 7, Rotation.CLOCKWISE_90),
                new Vec3(1, 1.0 / 256, 1), "Captured Farm is centered in its rotated 2x2 footprint");
        player.setYRot(Direction.SOUTH.toYRot());
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var replacement = FacilityBlock.find(level, origin, test.getBlockState(FARM));
        action(test, player, replacement, FARM, "assign", worker.getUUID());
        test.assertValueEqual(data.assignment(worker.getUUID()), replacement, "The released worker can join a replacement Farm");
        test.succeed();
    }

    static void compactFootprints(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkCompactPlots");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var origin = FARM;
        var absoluteOrigin = test.absolutePos(origin);
        test.assertValueEqual(test.getBlockState(HALL).getLightDampening(), 0, "The Town Hall lets skylight through");
        for (FacilityBlock block : new FacilityBlock[] {ColoniesContent.MINE.get(), ColoniesContent.REPAIR_STATION.get(),
                ColoniesContent.FORGE.get(), ColoniesContent.FARM.get(), ColoniesContent.LUMBERYARD.get(),
                ColoniesContent.QUARRY.get(), ColoniesContent.WAREHOUSE.get(), ColoniesContent.HUSBANDRY.get()}) {
            var kind = block.kind();
            int width = switch (kind) {
                case MINE, REPAIR_STATION, FORGE -> 1;
                default -> 2;
            };
            var outside = origin.east(width);
            test.setBlock(outside, Blocks.STONE);
            for (var facing : Direction.Plane.HORIZONTAL) {
                player.setYRot(facing.getOpposite().toYRot());
                place(test, player, origin, new ItemStack(block));
                var facility = FacilityBlock.find(level, absoluteOrigin, test.getBlockState(origin));
                test.assertTrue(facility != null && facility.plot().compact(), kind + " saves a compact plot");
                test.assertBlockProperty(origin, FacilityBlock.FACING, facing);
                var farTile = origin.offset(width - 1, 0, width - 1);
                int solidTiles = 0;
                for (var tile : BlockPos.betweenClosed(origin, farTile)) {
                    test.assertTrue(FacilityBlock.find(level, test.absolutePos(tile), test.getBlockState(tile)) == facility,
                            kind + " uses each tile in its compact plot");
                    var tileState = test.getBlockState(tile);
                    test.assertValueEqual(tileState.getLightDampening(), 0, kind + " lets skylight through each plot tile");
                    var outline = tileState.getShape(level, test.absolutePos(tile));
                    if (!outline.isEmpty()) {
                        test.assertTrue(outline.bounds().getYsize() < 1, kind + " has a scaled selection outline");
                    }
                    if (!tileState.getCollisionShape(level, test.absolutePos(tile)).isEmpty()) {
                        solidTiles++;
                    }
                }
                test.assertTrue(solidTiles > 0, kind + " has a physical collision shape");
                test.assertBlockPresent(Blocks.STONE, outside);
                test.assertBlockPresent(Blocks.AIR, origin.south(width));
                test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(farTile)), kind + " can pack from the corner");
                test.assertBlockPresent(Blocks.AIR, origin);
                test.assertBlockPresent(Blocks.AIR, farTile);
            }
            test.setBlock(outside, Blocks.AIR);
        }
        test.succeed();
    }

    static void miniatureBreakSkylight(GameTestHelper test) {
        var level = test.getLevel();
        var light = level.getChunkSource().getLightEngine();
        var player = new MenuPlayer(level, "ClockworkLightCleanup");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var hallCorner = HALL.south().east();
        var farmCorner = FARM.south().east();
        var tiles = List.of(HALL, hallCorner, FARM, farmCorner);
        test.startSequence()
                .thenWaitUntil(() -> {
                    for (var tile : tiles) {
                        test.assertValueEqual(level.getBrightness(LightLayer.SKY, test.absolutePos(tile)), 15, "Skylight over the miniature");
                    }
                })
                .thenExecute(() -> {
                    var sections = new HashMap<SectionPos, DataLayer>();
                    for (var tile : tiles) {
                        var pos = test.absolutePos(tile);
                        var section = SectionPos.of(pos);
                        var sky = sections.computeIfAbsent(section, key -> light.getLayerListener(LightLayer.SKY).getDataLayerData(key).copy());
                        sky.set(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, 14);
                    }
                    sections.forEach((section, sky) -> light.queueSectionData(LightLayer.SKY, section, sky));
                })
                .thenWaitUntil(() -> {
                    for (var tile : tiles) {
                        test.assertValueEqual(level.getBrightness(LightLayer.SKY, test.absolutePos(tile)), 14, "Seeded stale skylight");
                    }
                })
                .thenExecute(() -> {
                    test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(farmCorner)), "Pack Farm from its corner");
                    test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(hallCorner)), "Pack Town Hall from its corner");
                })
                .thenWaitUntil(() -> {
                    for (var tile : tiles) {
                        test.assertBlockPresent(Blocks.AIR, tile);
                        test.assertValueEqual(level.getBrightness(LightLayer.SKY, test.absolutePos(tile)), 15, "Skylight restored on every removed tile");
                    }
                })
                .thenSucceed();
    }

    static void miniatureCollision(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkCollision");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var warehouse = new BlockPos(6, 1, 5);
        player.setYRot(Direction.SOUTH.toYRot());
        place(test, player, warehouse, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var absoluteWarehouse = test.absolutePos(warehouse);
        var state = test.getBlockState(warehouse);
        var solid = state.getCollisionShape(level, absoluteWarehouse).toAabbs().stream()
                .filter(box -> box.maxY > 0.25).findFirst().orElseThrow();
        var target = Vec3.atLowerCornerOf(absoluteWarehouse).add(solid.getCenter());
        test.assertFalse(level.noCollision(player, AABB.ofSize(target, 0.02, 0.02, 0.02)), "A solid miniature blocks movement");
        var hit = level.clip(new ClipContext(target.add(0, 2, 0), target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        test.assertValueEqual(hit.getBlockPos(), absoluteWarehouse, "Aiming at the miniature selects its world tile");
        var margin = Vec3.atLowerCornerOf(absoluteWarehouse).add(0.02, 0.7, 0.02);
        hit = level.clip(new ClipContext(margin.add(0, 2, 0), margin, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        test.assertTrue(hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS, "Empty space beside the model is not picked");

        var yard = new BlockPos(10, 1, 5);
        var lumberyard = ColoniesContent.LUMBERYARD.get();
        place(test, player, yard, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var absoluteYard = test.absolutePos(yard);
        var openGround = Vec3.atLowerCornerOf(absoluteYard).add(0.75, 0, 0.7);
        var gap = AABB.ofSize(openGround.add(0, 0.08, 0), 0.02, 0.14, 0.02);
        test.assertTrue(level.noCollision(player, gap), "The Lumberyard's interior ground stays walkable");
        hit = level.clip(new ClipContext(openGround.add(0, 2, 0), openGround.subtract(0, 0.5, 0),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        test.assertValueEqual(hit.getBlockPos(), absoluteYard, "A click on the open Lumberyard ground selects the facility");
        player.setItemInHand(HAND, ItemStack.EMPTY);
        test.assertTrue(player.gameMode.useItemOn(player, level, ItemStack.EMPTY, HAND, hit).consumesAction()
                && player.containerMenu instanceof WorkplaceMenu, "Open ground provides the normal workplace interaction");
        var corner = yard.offset(1, 0, 1);
        var firstOutline = lumberyard.buildingOutline(test.getBlockState(yard), level, absoluteYard);
        var otherOutline = lumberyard.buildingOutline(test.getBlockState(corner), level, test.absolutePos(corner));
        test.assertValueEqual(otherOutline.origin(), absoluteYard, "Both tiles highlight from the same origin");
        test.assertTrue(firstOutline.shape() == otherOutline.shape() && firstOutline.shape().bounds().getXsize() > 1,
                "Hovering any tile highlights the entire structure");

        var worker = recruit(test, player, warehouse.north(2));
        var destination = test.absolutePos(warehouse.south(3));
        test.startSequence()
                .thenExecuteAfter(4, () -> {
                    var path = worker.getNavigation().createPath(destination, 0);
                    test.assertTrue(path != null && path.canReach(), "The miniature golem can navigate past the Warehouse");
                    boolean usedOpenSpace = false;
                    for (int i = 0; i < path.getNodeCount(); i++) {
                        var node = path.getNode(i).asBlockPos();
                        if (node.getX() >= absoluteWarehouse.getX() && node.getX() <= absoluteWarehouse.getX() + 1
                                && node.getZ() >= absoluteWarehouse.getZ() && node.getZ() <= absoluteWarehouse.getZ() + 1) {
                            usedOpenSpace |= level.getBlockState(node).getBlockPathType(level, node, worker)
                                    == net.minecraft.world.level.pathfinder.PathType.BLOCKED;
                            test.assertValueEqual(node.getY(), absoluteWarehouse.getY(), "The route stays off the Warehouse roof");
                            var feet = Vec3.atBottomCenterOf(node).add(0, 0.004, 0);
                            test.assertTrue(level.noCollision(worker, worker.getBoundingBox().move(feet.subtract(worker.position()))),
                                    "Any Warehouse waypoint must have clearance for the whole golem");
                        }
                    }
                    test.assertTrue(usedOpenSpace, "The route uses clear space in a tile with miniature geometry");
                    worker.getNavigation().moveTo(path, 1.0);
                })
                .thenWaitUntil(() -> test.assertTrue(worker.distanceToSqr(Vec3.atBottomCenterOf(destination)) < 0.64,
                        "The golem follows the route to the far side of the miniature"))
                .thenSucceed();
    }

    static void golemTravelScale(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkTravelScale");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var workerStart = new BlockPos(7, 1, 3);
        var vanillaStart = new BlockPos(10, 1, 3);
        var carrierStart = new BlockPos(13, 1, 3);
        var worker = recruit(test, player, workerStart, MechanicalTrait.SMOOTH_GEARS);
        var carrier = recruit(test, player, carrierStart, MechanicalTrait.SMOOTH_GEARS);
        carrier.setMaintenance(level, MaintenanceSettings.maxCondition(), 44);
        carrier.showCargo(new ItemStack(Items.GRAVEL));
        double grease = MaintenanceSettings.speedMultiplier(carrier.lubrication(level));
        var vanilla = test.spawn(EntityType.COPPER_GOLEM, vanillaStart);
        vanilla.getBrain().removeAllBehaviors();
        var carrierStride = new float[1];
        test.onEachTick(() -> {
            // Vanilla runs this update on the client, so sample it explicitly during the server test.
            worker.calculateEntityAnimation(false);
            carrier.calculateEntityAnimation(false);
            carrierStride[0] = Math.max(carrierStride[0], carrier.walkAnimation.speed());
            vanilla.calculateEntityAnimation(false);
        });
        var starts = new Vec3[3];
        test.startSequence()
                .thenExecuteAfter(4, () -> {
                    starts[0] = worker.position();
                    starts[1] = vanilla.position();
                    starts[2] = carrier.position();
                    var workerGoal = test.absolutePos(workerStart.south(9));
                    var vanillaGoal = test.absolutePos(vanillaStart.south(9));
                    var carrierGoal = test.absolutePos(carrierStart.south(9));
                    test.assertTrue(worker.getNavigation().moveTo(workerGoal.getX() + 0.5, workerGoal.getY(), workerGoal.getZ() + 0.5, 1),
                            "The miniature starts its measuring route");
                    test.assertTrue(vanilla.getNavigation().moveTo(vanillaGoal.getX() + 0.5, vanillaGoal.getY(), vanillaGoal.getZ() + 0.5, 1),
                            "The vanilla golem starts the equivalent route");
                    test.assertTrue(carrier.getNavigation().moveTo(carrierGoal.getX() + 0.5, carrierGoal.getY(), carrierGoal.getZ() + 0.5, grease),
                            "The low-grease carrier starts a slower route while holding gravel");
                })
                .thenExecuteAfter(45, () -> {
                    double vanillaDistance = vanilla.position().subtract(starts[1]).horizontalDistance();
                    double workerDistance = worker.position().subtract(starts[0]).horizontalDistance();
                    test.assertTrue(vanillaDistance > 2 && Math.abs(workerDistance / vanillaDistance - 0.25) < 0.02,
                            "Over the same travel time a miniature walks about a quarter as far as a vanilla golem");
                    test.assertTrue(vanilla.walkAnimation.speed() > 0.1F
                                    && Math.abs(worker.walkAnimation.speed() - vanilla.walkAnimation.speed()) < 0.04F,
                            "The miniature keeps the vanilla walk animation speed");
                    test.assertTrue(Math.abs(worker.walkAnimation.position() / vanilla.walkAnimation.position() - 1) < 0.08F,
                            "Both golems advance their walk cycle at the same rate");
                    double carryDistance = carrier.position().subtract(starts[2]).horizontalDistance();
                    test.assertTrue(carryDistance > 0.15 && carryDistance < workerDistance,
                            "The carrier walks at a reduced travel speed");
                    test.assertTrue(carrierStride[0] >= 0.24F && carrier.walkAnimation.position() > 1,
                            "The slower carrier uses visible walk cycles instead of sliding");
                    starts[0] = worker.position();
                    starts[2] = carrier.position();
                })
                .thenExecuteAfter(8, () -> {
                    assertApproachPace(test, worker, starts[0], 1);
                    assertApproachPace(test, carrier, starts[2], grease);
                })
                .thenSucceed();
    }

    private static void assertApproachPace(GameTestHelper test, MiniatureGolem worker, Vec3 previous, double speed) {
        var start = worker.position();
        var displacement = start.subtract(previous);
        double walkingStride = displacement.horizontalDistance() / 8;
        worker.stepAtTravelPace(start.add(displacement.normalize()), speed, true);
        double approachStride = worker.position().subtract(start).horizontalDistance();
        test.assertTrue(walkingStride > 0 && Math.abs(approachStride / walkingStride - 1) < 0.25,
                "The short approach keeps the navigation pace (walking " + walkingStride + ", approach " + approachStride + ")");
    }

    static void forgeRouteAroundAnimalPen(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ForgeDetourOwner");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var pen = new BlockPos(6, 1, 6);
        var forgePos = pen.east(4).south();
        player.setYRot(Direction.SOUTH.toYRot());
        place(test, player, pen, new ItemStack(ColoniesContent.HUSBANDRY_ITEM.get()));
        player.setYRot(Direction.EAST.toYRot());
        place(test, player, forgePos, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var forge = FacilityBlock.find(level, test.absolutePos(forgePos), test.getBlockState(forgePos));
        forge.inventory().setItem(net.sprocketgames.clockwork.colonies.ForgeCatalog.FIRST_INPUT, new ItemStack(Items.RAW_COPPER));
        forge.inventory().setItem(net.sprocketgames.clockwork.colonies.ForgeCatalog.FUEL_SLOT, new ItemStack(Items.COAL));
        var start = pen.west(2).south();
        var worker = recruit(test, player, start);
        test.assertTrue(ColoniesData.get(level).assign(forge, worker.getUUID()), "The metallurgist is assigned across the pen");
        int ground = test.absolutePos(start).getY();
        test.onEachTick(() -> test.assertTrue(worker.getY() < ground + 0.22,
                "A metallurgist crossing level ground never jumps over the pen"));
        test.succeedWhen(() -> test.assertTrue(forge.experience() > 0, "The metallurgist gets to the Forge and smelts the copper"));
    }

    static void blockedWorkerRoutes(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkRouteStatus");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        var worker = recruit(test, player, new BlockPos(13, 1, 4));
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var mineEntrance = ProducerWork.entrance(mine);
        var storageEntrance = ProducerWork.entrance(warehouse);
        level.setBlockAndUpdate(mineEntrance, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(storageEntrance, Blocks.STONE.defaultBlockState());
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(mine, worker.getUUID()), "Assign the miner");
        test.startSequence().thenWaitUntil(() -> test.assertValueEqual(worker.workWarning(), Optional.of(
                        Component.translatable("clockwork_core.golem.route_blocked", mine.displayName())),
                        "The obstruction reports the assigned Mine when its entrance is blocked"))
                .thenExecute(() -> level.setBlockAndUpdate(mineEntrance, Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> test.assertTrue(mine.experience() > 0 && worker.workWarning().isEmpty(),
                        "Clearing the entrance clears the warning and allows work"))
                .thenExecute(() -> {
                    int amount = 12 - data.cargoCount(worker.getUUID());
                    test.assertTrue(amount > 0 && data.produce(level, worker.getUUID(), new ItemStack(Items.COAL, amount)),
                            "Fill the miner's cargo to trigger a Warehouse delivery");
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.workWarning(), Optional.of(
                                Component.translatable("clockwork_core.golem.route_blocked", warehouse.displayName())),
                        "The warning names the obstructed Warehouse while the miner carries a load"))
                .thenExecute(() -> {
                    for (int slot = 0; slot < warehouse.inventory().getContainerSize(); slot++) {
                        warehouse.inventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                    }
                    level.setBlockAndUpdate(storageEntrance, Blocks.AIR.defaultBlockState());
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.workWarning(), Optional.of(
                                Component.translatable("clockwork_core.golem.storage_full", warehouse.displayName())),
                        "A full Warehouse has a distinct warning when the entrance is clear"))
                .thenExecute(warehouse.inventory()::clearContent)
                .thenWaitUntil(() -> test.assertTrue(warehouse.inventory().countItem(Items.COAL) > 0 && worker.workWarning().isEmpty(),
                        "Clearing the Warehouse entrance resumes delivery and clears the warning"))
                .thenSucceed();
    }

    static void growerDisplayBatches(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkDisplayBatches");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, LUMBERYARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var farm = FacilityBlock.find(level, test.absolutePos(FARM), test.getBlockState(FARM));
        var yard = FacilityBlock.find(level, test.absolutePos(LUMBERYARD), test.getBlockState(LUMBERYARD));
        var farmMarker = (FacilityMarker)level.getBlockEntity(test.absolutePos(FARM));
        var yardMarker = (FacilityMarker)level.getBlockEntity(test.absolutePos(LUMBERYARD));
        var farmer = recruit(test, player, FARM.north());
        var logger = recruit(test, player, LUMBERYARD.north());
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        logger.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(yard)));
        var data = ColoniesData.get(level);
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        yard.inventory().setItem(0, new ItemStack(Items.OAK_SAPLING));
        stockGrowerTool(farm);
        stockGrowerTool(yard);
        test.assertTrue(data.assign(farm, farmer.getUUID()) && data.assign(yard, logger.getUUID()), "Assign both growers");
        var warehouse = addWarehouse(test, player);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(farm.goodsCount() >= 3 && yard.goodsCount() >= 3,
                        "Both growers complete several ordinary harvests"))
                .thenExecute(() -> {
                    int crop = farmMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1);
                    int tree = yardMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1);
                    test.assertTrue(crop > 0 && crop < 8 && tree > 0 && tree < 8, "Neither visible crop regrows at every harvest");
                })
                .thenWaitUntil(() -> test.assertTrue(farmMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1) == 8,
                        "The crop matures before its goods leave"))
                .thenWaitUntil(() -> test.assertTrue(yardMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1) == 8,
                        "The trees mature before their goods leave"))
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().getItems().stream().mapToInt(ItemStack::getCount).sum(), 24,
                        "Both batches reach the Warehouse"))
                .thenExecute(() -> {
                    test.assertTrue(farmMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1) < 8
                                    && yardMarker.getUpdateTag(level.registryAccess()).getIntOr("visible_growth", -1) < 8,
                            "Both displays reset when the filled batches go out for delivery");
                })
                .thenSucceed();
    }

    static void growerFocus(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkGrowerFocus");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, LUMBERYARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var farm = FacilityBlock.find(level, test.absolutePos(FARM), test.getBlockState(FARM));
        var yard = FacilityBlock.find(level, test.absolutePos(LUMBERYARD), test.getBlockState(LUMBERYARD));
        var store = addWarehouse(test, player);
        stockGrowerTool(farm);
        stockGrowerTool(yard);

        var farmer = recruit(test, player, new BlockPos(6, 1, 3));
        var logger = recruit(test, player, new BlockPos(6, 1, 9));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(FARM.north())));
        use(test, player, FARM, new ItemStack(Items.WHEAT_SEEDS));
        action(test, player, farm, FARM, "assign", farmer.getUUID());
        focus(test, player, Items.WHEAT_SEEDS);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(LUMBERYARD.north())));
        use(test, player, LUMBERYARD, new ItemStack(Items.OAK_SAPLING));
        action(test, player, yard, LUMBERYARD, "assign", logger.getUUID());
        int[] appleCountBeforeFocus = {0};

        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(store.inventory().countItem(Items.WHEAT_SEEDS) > 0, "A focused Farm delivers seeds");
                    test.assertTrue(yard.outputs(level).stream().anyMatch(output -> store.inventory().countItem(output.item()) > 0),
                            "A mixed Lumberyard delivers an eligible tree product");
                })
                .thenExecute(() -> {
                    test.assertValueEqual(store.inventory().countItem(Items.WHEAT), 0, "A focused Farm only delivers its chosen output");
                    appleCountBeforeFocus[0] = store.inventory().countItem(Items.APPLE);
                    use(test, player, LUMBERYARD, ItemStack.EMPTY);
                    focus(test, player, Items.APPLE);
                })
                .thenWaitUntil(() -> test.assertTrue(store.inventory().countItem(Items.APPLE) > appleCountBeforeFocus[0],
                        "The next Lumberyard delivery adds apples after selecting the oak by-product"))
                .thenExecute(() -> {
                    var menu = (WorkplaceMenu) player.containerMenu;
                    menu.clicked(0, 0, ContainerInput.PICKUP, player);
                    test.assertTrue(yard.focuses().isEmpty(), "Removing the oak sapling clears the incompatible focus");
                    test.assertTrue(menu.view().outputs().isEmpty(), "The screen no longer offers an oak harvest");
                    test.assertTrue(farm.inventory().getItem(0).is(Items.WHEAT_SEEDS), "Harvesting keeps the planting supply");
                })
                .thenSucceed();
    }

    private static void verifyPackedAssignmentMigration(GameTestHelper test, ColoniesData.Facility farm, UUID worker) {
        var level = test.getLevel();
        var server = level.getServer();
        var world = server.getWorldPath(LevelResource.ROOT);
        server.getDataStorage().saveAndJoin();
        var relativePath = "clockwork_colonies/workplaces.dat";
        try {
            var snapshot = NbtIo.readCompressed(world.resolve("data").resolve(relativePath), NbtAccounter.create(2 * 1024 * 1024));
            var entry = snapshot.getCompoundOrEmpty("data").getListOrEmpty("facilities").stream()
                    .map(tag -> tag.asCompound().orElseThrow())
                    .filter(site -> site.read("id", UUIDUtil.CODEC).filter(farm.id()::equals).isPresent())
                    .findFirst().orElseThrow();
            entry.remove("plot");
            var cargo = snapshot.getCompoundOrEmpty("data").getListOrEmpty("cargo").stream()
                    .map(tag -> tag.asCompound().orElseThrow())
                    .filter(load -> load.read("worker", UUIDUtil.CODEC).filter(worker::equals).isPresent())
                    .findFirst().orElseThrow();
            var legacyStack = new net.minecraft.nbt.CompoundTag();
            legacyStack.putString("id", "minecraft:wheat");
            legacyStack.putInt("count", 21);
            cargo.remove("contents");
            cargo.remove("delivering");
            cargo.put("stack", legacyStack);

            var folder = Files.createTempDirectory(world, "packed-workplace-");
            var file = folder.resolve(relativePath);
            try {
                Files.createDirectory(file.getParent());
                NbtIo.writeCompressed(snapshot, file);
                try (var storage = new SavedDataStorage(folder, DataFixers.getDataFixer(), level.registryAccess())) {
                    var restored = ColoniesData.get(storage);
                    test.assertTrue(restored.facility(farm.id()).worker() == null && restored.assignment(worker) == null,
                            "A legacy packed Farm releases its worker on load");
                    test.assertTrue(restored.cargo(worker).is(Items.WHEAT), "Clearing a stale assignment preserves cargo");
                    test.assertValueEqual(restored.cargoCount(worker), 21, "The old single-stack format preserves all items");
                    test.assertValueEqual(restored.cargoContents(worker).stream().map(ItemStack::getCount).toList(),
                            java.util.List.of(16, 5), "Legacy cargo splits at the new slot limit");
                }
            } finally {
                Files.deleteIfExists(file);
                Files.deleteIfExists(file.getParent());
                Files.deleteIfExists(folder);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void verifySkillAndStatue(GameTestHelper test, ServerPlayer player, MiniatureGolem logger,
                                             ColoniesData.Facility yard) {
        var level = test.getLevel();
        var skill = ClockworkColonies.id("lumberyard");
        for (int i = 0; i < 103; i++) {
            logger.gainExperience(level, skill);
        }
        test.assertValueEqual(logger.workYield(level, skill), 2, "Experience improves the next harvest");
        var data = ColoniesData.get(level);
        test.assertTrue(data.produce(level, logger.getUUID(), new ItemStack(Items.SPRUCE_LOG, 2)), "Queue logs for the lifecycle test");
        test.assertTrue(data.produce(level, logger.getUUID(), new ItemStack(Items.SPRUCE_SAPLING)), "Queue a second cargo type");
        var statue = new BlockPos(4, 1, 11);
        var site = test.absolutePos(statue);
        logger.snapTo(Vec3.atBottomCenterOf(site));
        logger.freezeIntoMiniature(level);
        test.assertValueEqual(yard.worker(), logger.getUUID(), "A placed frozen worker remains assigned");
        test.assertValueEqual(data.cargoCount(logger.getUUID()), 3, "Freezing keeps both cargo stacks");
        player.snapTo(Vec3.atBottomCenterOf(site.north()));
        use(test, player, statue, new ItemStack(Items.IRON_AXE));
        var revived = (MiniatureGolem) level.getEntity(logger.getUUID());
        test.assertTrue(revived != null, "Revival restores the same worker");
        test.assertValueEqual(revived.professionExperience(level, skill), 104, "Revival preserves Logging XP");
        test.assertValueEqual(data.cargoCount(revived.getUUID()), 3, "Revival keeps both cargo stacks");
        revived.freezeIntoMiniature(level);
        player.snapTo(Vec3.atBottomCenterOf(site.north()));
        test.assertTrue(player.gameMode.destroyBlock(site), "Pick up the frozen worker");
        test.assertTrue(yard.worker() == null, "A portable worker frees the workplace position");
        test.assertValueEqual(data.cargoCount(logger.getUUID()), 0, "Statue pickup moves the batch to workplace recovery");
        var statues = level.getEntitiesOfClass(ItemEntity.class, new AABB(site).inflate(2),
                drop -> drop.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get()));
        test.assertValueEqual(statues.size(), 1, "One portable worker");
        var stamp = statues.getFirst().getItem().get(DataComponents.CUSTOM_DATA).copyTag();
        var token = stamp.read("token", UUIDUtil.CODEC).orElseThrow();
        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var portable = GolemRecords.get(disk).find(logger.getUUID(), token, GolemRecords.Form.PORTABLE);
            test.assertTrue(portable != null, "The portable worker keeps its persistent identity");
            test.assertValueEqual(portable.experience().get(skill), 104, "Experience survives freezing, pickup and reload");
        }
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(LUMBERYARD.north())));
        use(test, player, LUMBERYARD, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.view().recovery(), "The packed worker's mixed cargo is recoverable");
        int recover = WorkplaceMenu.buttonId(menu.view().revision(), WorkplaceMenu.RECOVER);
        test.assertTrue(menu.clickMenuButton(player, recover), "Recover both cargo stacks");
        test.assertValueEqual(player.getInventory().countItem(Items.SPRUCE_LOG), 2, "Both logs were recovered");
        test.assertValueEqual(player.getInventory().countItem(Items.SPRUCE_SAPLING), 1, "The sapling was recovered");
        test.assertFalse(menu.clickMenuButton(player, recover), "The same recovery cannot duplicate the cargo");
    }

    private static void checkQuarryWallShapes(GameTestHelper test) {
        var kind = FacilityKind.QUARRY;
        var intact = kind.structure().blocks();
        var ruined = kind.ruinedStructure().blocks();
        var level = test.getLevel();
        var origin = test.absolutePos(QUARRY);
        var missing = intact.entrySet().stream().filter(entry -> entry.getKey().getY() > 1
                && !ruined.containsKey(entry.getKey()) && entry.getValue().isCollisionShapeFullBlock(level, origin))
                .findFirst().orElseThrow().getKey();
        var block = ColoniesContent.QUARRY.get();
        for (var facing : Direction.Plane.HORIZONTAL) {
            var point = kind.layout.position(missing.getX() + 0.5, missing.getY() + 0.5, missing.getZ() + 0.5,
                    kind.rotation(facing));
            var tile = BlockPos.containing(point.x, 0, point.z);
            var pos = origin.offset(tile);
            var local = point.subtract(Vec3.atLowerCornerOf(tile));
            for (boolean abandoned : new boolean[] {false, true}) {
                var state = block.defaultBlockState().setValue(FacilityBlock.COMPACT, true).setValue(FacilityBlock.FACING, facing)
                        .setValue(block.tileX(), tile.getX()).setValue(block.tileZ(), tile.getZ())
                        .setValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED, abandoned);
                var outline = block.buildingOutline(state, level, pos).shape();
                test.assertValueEqual(outline.toAabbs().stream().anyMatch(box -> box.contains(point)), !abandoned,
                        "Quarry highlight follows the visible wall facing " + facing);
                test.assertValueEqual(state.getCollisionShape(level, pos).toAabbs().stream().anyMatch(box -> box.contains(local)),
                        !abandoned, "Quarry collision follows the visible wall facing " + facing);
            }
        }
    }

    static void quarry(GameTestHelper test) {
        var level = test.getLevel();
        var template = level.getStructureManager().get(ClockworkColonies.id("quarry/level_1")).orElseThrow();
        var settings = new StructurePlaceSettings();
        test.assertValueEqual(template.getSize(), new Vec3i(16, 8, 16), "The Quarry capture spans one full chunk");
        test.assertTrue(template.filterBlocks(BlockPos.ZERO, settings, Blocks.GRASS_BLOCK).isEmpty(),
                "The Quarry leaves the natural terrain visible");
        test.assertValueEqual(template.filterBlocks(BlockPos.ZERO, settings, Blocks.COPPER_LANTERN.waxedExposed()).size(), 4,
                "The two entrance lights and two upper lights are present");
        checkQuarryWallShapes(test);

        var player = new MenuPlayer(level, "ClockworkQuarry");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var quarry = FacilityBlock.find(level, test.absolutePos(QUARRY), test.getBlockState(QUARRY));
        var store = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        test.assertTrue(quarry != null && store != null, "The Quarry registers with the colony");
        test.assertTrue(FacilityBlock.find(level, test.absolutePos(QUARRY.offset(1, 0, 1)),
                test.getBlockState(QUARRY.offset(1, 0, 1))) == quarry, "The whole 2x2 footprint links to the Quarry");
        var worker = recruit(test, player, new BlockPos(6, 1, 3));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(QUARRY.north())));
        action(test, player, quarry, QUARRY, "assign", worker.getUUID());
        test.assertValueEqual(quarry.worker(), worker.getUUID(), "Assign the quarry worker from the Quarry");
        var tool = new ItemStack(Items.STONE_PICKAXE);
        var outputs = java.util.List.of(Items.COBBLESTONE, Items.STONE, Items.SAND, Items.GRAVEL, Items.DIRT,
                Items.ANDESITE, Items.GRANITE, Items.CALCITE);
        var catalog = net.sprocketgames.clockwork.colonies.MineCatalog.get(level.getServer());
        test.assertValueEqual(catalog.quarry().stream().filter(entry -> entry.canHarvest(tool))
                        .map(net.sprocketgames.clockwork.colonies.MineCatalog.QuarryOutput::item).toList(), outputs,
                "The supplied tool can extract the advertised outputs");
        tool.setDamageValue(tool.getMaxDamage() - 2);
        primeWear(level, worker, tool, 2);
        var data = ColoniesData.get(level);

        test.startSequence()
                .thenExecuteAfter(160, () -> {
                    test.assertTrue(data.cargo(worker.getUUID()).isEmpty(), "A Quarry cannot work without a pickaxe");
                    test.assertTrue(store.inventory().isEmpty(), "An unequipped Quarry delivers nothing");
                    use(test, player, QUARRY, tool);
                })
                .thenWaitUntil(() -> test.assertTrue(data.cargo(worker.getUUID()).is(Items.COBBLESTONE),
                        "The quarry worker physically carries the first load"))
                .thenWaitUntil(() -> {
                    test.assertValueEqual(store.inventory().countItem(Items.CALCITE), 1,
                            "The final output reaches the Warehouse. Worker at " + test.relativeVec(worker.position())
                                    + ", holding " + data.cargoCount(worker.getUUID()) + " items");
                })
                .thenExecute(() -> {
                    for (var output : outputs) {
                        test.assertValueEqual(store.inventory().countItem(output), 1, "One delivered " + output);
                    }
                    test.assertValueEqual(worker.professionExperience(level, ClockworkColonies.id("quarry")), 8, "One Quarrying XP per load");
                    test.assertTrue(quarry.inventory().getItem(0).isEmpty(), "The eighth cycle reaches the second scheduled wear");
                    test.assertTrue(data.cargo(worker.getUUID()).isEmpty(), "Delivered cargo leaves the worker");
                })
                .thenSucceed();
    }

    static MiniatureGolem recruit(GameTestHelper test, ServerPlayer player, BlockPos statue) {
        return recruit(test, player, statue, MechanicalTrait.SMOOTH_GEARS);
    }

    static MiniatureGolem recruit(GameTestHelper test, ServerPlayer player, BlockPos statue, MechanicalTrait trait) {
        for (int attempt = 0; attempt < 256; attempt++) {
            var item = ShrinkingMachineTests.portable(test, null);
            var data = item.get(DataComponents.CUSTOM_DATA).copyTag();
            var id = data.read("golem", UUIDUtil.CODEC).orElseThrow();
            var token = data.read("token", UUIDUtil.CODEC).orElseThrow();
            var entry = GolemRecords.get(test.getLevel()).find(id, token, GolemRecords.Form.PORTABLE);
            if (entry.startingTrait() == trait) {
                place(test, player, statue, item);
                use(test, player, statue, new ItemStack(Items.IRON_AXE));
                return (MiniatureGolem) test.getLevel().getEntity(id);
            }
        }
        throw new IllegalStateException("Unable to recruit a golem with " + trait);
    }

    static void action(GameTestHelper test, ServerPlayer player, ColoniesData.Facility mine, String action, @Nullable UUID worker) {
        action(test, player, mine, MINE, action, worker);
    }

    static void action(GameTestHelper test, ServerPlayer player, ColoniesData.Facility mine, BlockPos tile, String action,
                               @Nullable UUID worker) {
        use(test, player, tile, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        var view = menu.view();
        if (action.equals("assign")) {
            test.assertTrue(menu.assignWorker(player, view.revision(), worker), "The workshop assigns the worker");
        } else {
            int button = WorkplaceMenu.buttonId(view.revision(), WorkplaceMenu.RELEASE);
            test.assertTrue(menu.clickMenuButton(player, button), "The workshop releases the worker");
        }
    }

    static void focus(GameTestHelper test, ServerPlayer player, net.minecraft.world.item.Item item) {
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.selectFocus(player, menu.view().revision(), Optional.of(item)),
                "The workplace accepts the available item as its focus");
    }

    static void place(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack item) {
        use(test, player, pos.below(), item);
        test.assertBlockNotPresent(Blocks.AIR, pos);
    }

    static void primeWear(ServerLevel level, MiniatureGolem worker, ItemStack tool, int completedCycles) {
        for (int cycle = 0; cycle < completedCycles; cycle++) {
            WorkplaceToolWear.completedCycle(level, worker, tool);
        }
    }

    static void stockGrowerTool(ColoniesData.Facility workplace) {
        workplace.inventory().setItem(workplace.kind().growerToolSlot(),
                new ItemStack(workplace.kind() == FacilityKind.FARM ? Items.IRON_HOE : Items.IRON_AXE));
    }

    static void use(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack item) {
        BlockPos target = test.absolutePos(pos);
        player.setItemInHand(HAND, item);
        test.assertTrue(player.gameMode.useItemOn(player, test.getLevel(), item, HAND,
                new BlockHitResult(target.getCenter(), Direction.UP, target, false)).consumesAction(), "Interaction at " + pos);
    }

    static final class MenuPlayer extends FakePlayer {
        private int nextMenuId;
        Component statusMessage = Component.empty();

        MenuPlayer(ServerLevel level, String name) {
            super(level, new GameProfile(UUID.randomUUID(), name));
        }

        @Override
        public void sendOverlayMessage(Component message) {
            statusMessage = message;
        }

        @Override
        public OptionalInt openMenu(@Nullable MenuProvider provider) {
            return openMenu(provider, (Consumer<RegistryFriendlyByteBuf>) null);
        }

        @Override
        public OptionalInt openMenu(@Nullable MenuProvider provider, @Nullable Consumer<RegistryFriendlyByteBuf> writer) {
            if (provider == null) {
                return OptionalInt.empty();
            }
            var menu = provider.createMenu(++nextMenuId, getInventory(), this);
            if (menu == null) {
                return OptionalInt.empty();
            }
            containerMenu = menu;
            return OptionalInt.of(menu.containerId);
        }
    }
}
