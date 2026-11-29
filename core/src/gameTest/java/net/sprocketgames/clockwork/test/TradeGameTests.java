
package net.sprocketgames.clockwork.test;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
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
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.ForgeCatalog;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.TradeMenu;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallData;

import static net.sprocketgames.clockwork.test.PhaseFiveGameTests.facility;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class TradeGameTests {
    private TradeGameTests() {}

    static void exports(GameTestHelper test) {
        var level = test.getLevel();
        var player = player(test, "TradeOwner");
        var stranger = player(test, "TradeGuest");
        var second = new BlockPos(5, 1, 5);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        placeAt(test, player, second, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var storage = facility(test, WAREHOUSE);
        var other = facility(test, second);
        var first = recruit(test, player, STATUE);
        var carrier = recruit(test, player, STATUE.south());
        var data = ColoniesData.get(level);
        assignHauler(test, player, WAREHOUSE, first.getUUID());
        assignHauler(test, player, second, carrier.getUUID());
        first.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(storage)));
        carrier.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(other)));

        for (var pos : List.of(WAREHOUSE, second)) {
            var warehouse = facility(test, pos);
            warehouse.inventory().setItem(0, new ItemStack(Items.DIAMOND, 16));
            warehouse.inventory().setItem(1, new ItemStack(Items.DIAMOND, 12));
            warehouse.inventory().setItem(2, new ItemStack(Items.DIRT, 32));
            standAt(test, player, pos);
            use(test, player, pos, ItemStack.EMPTY);
            var menu = (WarehouseMenu) player.containerMenu;
            test.assertTrue(menu.clickMenuButton(player, WarehouseMenu.lockButton(0, true)), "Reserve the first stack");
        }
        var hall = hall(test, player, HALL);
        var actions = hall.hallOptions().orElseThrow();
        test.assertFalse(actions.choices().get(1).allowed(), "Territory expansion is locked at Level 1");
        test.assertFalse(actions.choices().get(2).allowed(), "Worker expansion is locked at Level 1");
        test.assertTrue(hall(test, stranger, HALL).hallOptions().isEmpty(), "Guests cannot access a colony's trade controls");
        test.assertFalse(hall.clickMenuButton(stranger, 0), "Another player cannot trigger a menu action");
        test.assertTrue(hall.clickMenuButton(player, 0), "Trade is available at Level 1");
        var trade = (TradeMenu) player.containerMenu;
        for (var item : List.of(Items.COAL, Items.RAW_IRON, Items.DIAMOND, Items.COBBLESTONE, Items.WHEAT_SEEDS,
                Items.WHEAT, Items.OAK_LOG, Items.EGG, Items.BLACK_WOOL, Items.COPPER_INGOT, Items.GLASS,
                Items.GLOW_BERRIES, Items.WARPED_STEM)) {
            test.assertTrue(trade.view().products().stream().anyMatch(product -> product.item().equals(BuiltInRegistries.ITEM.getKey(item))),
                    "Trade finds defined output " + item);
        }
        var prices = trade.view().products().stream().collect(java.util.stream.Collectors.toMap(TradeMenu.Product::item, TradeMenu.Product::credits));
        var expectedPrices = java.util.Map.of(Items.RAW_COPPER, 1, Items.RAW_IRON, 2, Items.RAW_GOLD, 2, Items.COPPER_INGOT, 2,
                Items.IRON_INGOT, 3, Items.GOLD_INGOT, 4, Items.COBBLESTONE, 1, Items.STONE, 1, Items.GLASS, 2, Items.BRICK, 2);
        expectedPrices.forEach((item, value) -> test.assertValueEqual(prices.get(BuiltInRegistries.ITEM.getKey(item)), value,
                "Trade price for " + item));
        var diamond = BuiltInRegistries.ITEM.getKey(Items.DIAMOND);
        test.assertTrue(trade.view().products().stream().anyMatch(product -> product.item().equals(diamond) && !product.available()),
                "A known product is selectable before the colony can make it");
        trade.setCarried(new ItemStack(Items.DIAMOND, 3));
        test.assertTrue(trade.clickMenuButton(player, 0), "A carried item sets a ghost export");
        test.assertValueEqual(trade.getCarried().getCount(), 3, "Ghost slots never consume the player's item");
        test.assertFalse(trade.clickMenuButton(player, 1), "Duplicate exports are rejected");
        test.assertTrue(trade.clickMenuButton(player, TradeMenu.EXPORT_SLOTS), "A ghost slot can be cleared");
        test.assertTrue(trade.view().exports().getFirst().isEmpty(), "Clearing a ghost slot is synchronised");
        test.assertTrue(trade.clickMenuButton(player, 0), "Select the diamond export again");
        trade.setCarried(ItemStack.EMPTY);

        var savedEntity = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.startSequence().thenWaitUntil(() -> {
                    test.assertValueEqual(data.cargoCount(first.getUUID()), 12, "The first hauler picks up unlocked exports");
                    test.assertValueEqual(data.cargoCount(carrier.getUUID()), 12, "The second Warehouse can export at the same time");
                    test.assertValueEqual(trade.view().credits(), 0L, "Picking up does not sell the goods");
                })
                .thenExecute(() -> {
                    first.saveWithoutId(savedEntity);
                    first.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        test.assertValueEqual(ColoniesData.get(disk).cargoCount(first.getUUID()), 12,
                                "An interrupted export is saved with its full cargo");
                    }
                })
                .thenWaitUntil(() -> {
                    trade.broadcastChanges();
                    test.assertValueEqual(trade.view().credits(), 96L, "Only the loaded hauler completes a sale");
                })
                .thenExecute(() -> {
                    var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
                    restored.setUUID(first.getUUID());
                    restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), savedEntity.buildResult()));
                    test.assertTrue(level.addFreshEntity(restored), "Reload the same hauler");
                })
                .thenWaitUntil(() -> {
                    trade.broadcastChanges();
                    test.assertValueEqual(trade.view().credits(), 192L, "Each physical delivery earns its exact value once");
                })
                .thenExecuteAfter(110, () -> {
                    test.assertValueEqual(trade.view().credits(), 192L, "The same consignments are never sold again");
                    for (var warehouse : List.of(storage, other)) {
                        test.assertValueEqual(warehouse.inventory().countItem(Items.DIAMOND), 16, "Locked diamonds never leave stock");
                        test.assertValueEqual(warehouse.inventory().countItem(Items.DIRT), 32, "Unselected goods stay in stock");
                    }
                    test.assertValueEqual(data.cargoCount(first.getUUID()) + data.cargoCount(carrier.getUUID()), 0, "Both workers are available again");
                    var reopened = hall(test, player, HALL);
                    test.assertTrue(reopened.clickMenuButton(player, 0), "Reopen Trade");
                    var restored = (TradeMenu) player.containerMenu;
                    test.assertValueEqual(restored.view().credits(), 192L, "Trade Credits belong to the colony");
                    test.assertValueEqual(restored.view().exports().getFirst().orElseThrow(), diamond, "The selection belongs to the colony");
                    assertSavedTrade(test, storage.settlement(), 192L, diamond);
                    storage.inventory().setItem(1, new ItemStack(Items.DIAMOND));
                })
                .thenExecuteAfter(450, () -> test.assertValueEqual(storage.inventory().countItem(Items.DIAMOND),
                        17, "A small export waits for more stock"))
                .thenWaitUntil(() -> {
                    var menu = (TradeMenu) player.containerMenu;
                    menu.broadcastChanges();
                    test.assertValueEqual(menu.view().credits(), 200L, "The last item eventually ships on its own");
                })
                .thenSucceed();
    }

    static void priorityAndReturn(GameTestHelper test) {
        var level = test.getLevel();
        var player = player(test, "TradeRestock");
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        placeAt(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var data = ColoniesData.get(level);
        var forge = facility(test, MINE);
        var warehouse = facility(test, WAREHOUSE);
        var smith = recruit(test, player, STATUE);
        var hauler = recruit(test, player, STATUE.south());
        test.assertTrue(data.assign(forge, smith.getUUID()), "Assign the metallurgist");
        assignHauler(test, player, WAREHOUSE, hauler.getUUID());
        hauler.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        warehouse.inventory().setItem(0, new ItemStack(Items.DIAMOND, 12));
        warehouse.inventory().setItem(1, new ItemStack(Items.RAW_COPPER, 12));
        warehouse.inventory().setItem(2, new ItemStack(Items.COAL, 12));
        var trade = openTrade(test, player);
        trade.setCarried(new ItemStack(Items.DIAMOND));
        test.assertTrue(trade.clickMenuButton(player, 0), "Offer diamonds for sale");
        trade.setCarried(ItemStack.EMPTY);

        var active = new TradeMenu[] {trade};
        test.startSequence().thenWaitUntil(() -> {
                    var load = data.cargoContents(hauler.getUUID());
                    test.assertTrue(load.stream().anyMatch(stack -> stack.is(Items.RAW_COPPER))
                            && load.stream().anyMatch(stack -> stack.is(Items.COAL)), "Forge restocking is picked ahead of export");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.DIAMOND), 12, "The sale has not started");
                })
                .thenWaitUntil(() -> test.assertTrue(forge.inventory().countItem(Items.RAW_COPPER) > 0
                        && forge.inventory().countItem(Items.COAL) > 0, "The Forge receives supplies"))
                .thenExecute(() -> {
                    standAt(test, player, MINE);
                    action(test, player, forge, MINE, "release", null);
                    active[0] = openTrade(test, player);
                })
                .thenWaitUntil(() -> test.assertValueEqual(data.cargoContents(hauler.getUUID()).stream()
                                .filter(stack -> stack.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum(),
                        12, "The hauler takes the export after its supply job"))
                .thenExecute(() -> {
                    test.assertTrue(active[0].clickMenuButton(player, TradeMenu.EXPORT_SLOTS), "Clearing the selection cancels the trip");
                    for (int slot = 0; slot < warehouse.inventory().getContainerSize(); slot++) {
                        warehouse.inventory().setItem(slot, new ItemStack(Items.DIRT, 64));
                    }
                })
                .thenExecuteAfter(160, () -> {
                    test.assertValueEqual(active[0].view().credits(), 0L, "A cancelled export earns no credits");
                    test.assertValueEqual(data.cargoCount(hauler.getUUID()), 12, "A full destination does not destroy the cancelled load");
                    warehouse.inventory().removeItemNoUpdate(0);
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(warehouse.inventory().countItem(Items.DIAMOND), 12, "Cancelled goods are returned once space opens");
                    test.assertValueEqual(data.cargoCount(hauler.getUUID()), 0, "The repaid goods are no longer carried");
                })
                .thenSucceed();
    }

    static void expansion(GameTestHelper test) {
        var level = test.getLevel();
        var player = player(test, "ExpansionOwner");
        var hallPos = new BlockPos(5, 1, 5);
        var storagePos = new BlockPos(8, 1, 3);
        var origin = test.absolutePos(hallPos);
        placeAt(test, player, hallPos, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, storagePos, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        standAt(test, player, hallPos);
        try {
            var hallBlock = (TownHallBlock) level.getBlockState(origin).getBlock();
            test.assertValueEqual(hallBlock.changeBuildingLevel(player, origin, level.getBlockState(origin), true), 2, "Fixture reaches Level 2");
            test.assertValueEqual(hallBlock.changeBuildingLevel(player, origin, level.getBlockState(origin), true), 3, "Fixture reaches Level 3");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
            throw new AssertionError(exception);
        }

        var neighbour = player(test, "ExpansionNeighbour");
        var neighbourPos = hallPos.east(16);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) test.setBlock(neighbourPos.offset(x, -1, z), Blocks.STONE);
        }
        placeAt(test, neighbour, neighbourPos, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var warehouse = facility(test, storagePos);
        var hauler = recruit(test, player, new BlockPos(7, 1, 4));
        assignHauler(test, player, storagePos, hauler.getUUID());
        ColonyAdvancementGameTests.train(level, hauler, Identifier.fromNamespaceAndPath("clockwork_colonies", "hauling"), 5);
        var colony = warehouse.settlement();
        var residents = net.sprocketgames.clockwork.core.golem.GolemRecords.get(level);
        for (int slot = 0; slot < 12; slot++) residents.revive(residents.createPortable(), colony, 12);
        test.assertValueEqual(residents.admittedCount(colony), 12, "The existing twelve slots are full");
        test.assertValueEqual(residents.waitingCount(colony), 1, "One golem is waiting to join");
        hauler.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        for (int slot = 0; slot < 24; slot++) warehouse.inventory().setItem(slot, new ItemStack(Items.DIAMOND, 64));

        var menu = hall(test, player, hallPos);
        var options = menu.hallOptions().orElseThrow();
        test.assertValueEqual(menu.roster().orElseThrow().size(), 12, "The Town Hall roster excludes the waiting golem");
        test.assertValueEqual(residents.colonyMembers(colony).size(), 12, "Only admitted golems count towards colony requirements");
        test.assertValueEqual(options.workforce(), new net.sprocketgames.clockwork.core.townhall.TownHallOptions.Workforce(0, 12, 0),
                "An assigned hauler without a task still counts as idle");
        hauler.setCondition(level, 0);
        menu.broadcastChanges();
        test.assertValueEqual(menu.hallOptions().orElseThrow().workforce(),
                new net.sprocketgames.clockwork.core.townhall.TownHallOptions.Workforce(0, 11, 1),
                "A broken hauler is unavailable and retains its admitted slot");
        hauler.setCondition(level, 100);
        test.assertFalse(options.choices().get(1).allowed(), "Credits are needed before buying territory");
        test.assertTrue(menu.clickMenuButton(player, 0), "Open Trade");
        var trade = (TradeMenu) player.containerMenu;
        trade.setCarried(new ItemStack(Items.DIAMOND));
        test.assertTrue(trade.clickMenuButton(player, 0), "Select sale goods");
        trade.setCarried(ItemStack.EMPTY);

        var remaining = new TradeMenu[] {trade};
        test.startSequence().thenWaitUntil(() -> {
                    trade.broadcastChanges();
                    var diagnostic = hauler.diagnostic(level);
                    test.assertTrue(trade.view().credits() >= 720, "Physical sales fund both purchases. Balance "
                            + trade.view().credits() + ", cargo " + ColoniesData.get(level).cargoCount(hauler.getUUID())
                            + ", hauler " + hauler.position().subtract(Vec3.atLowerCornerOf(origin))
                            + ", on ground " + hauler.onGround() + ", status " + diagnostic.state().getString()
                            + ", last skip " + (diagnostic.lastSkip() == null ? "" : diagnostic.lastSkip().getString()));
                })
                .thenExecute(() -> {
                    long credits = trade.view().credits();
                    var townHall = hall(test, player, hallPos);
                    var before = townHall.hallOptions().orElseThrow();
                    int territoryButton = DetailsMenu.hallButton(1, before);
                    test.assertTrue(townHall.clickMenuButton(player, territoryButton), "Buy two more blocks of territory");
                    var afterTerritory = townHall.hallOptions().orElseThrow();
                    test.assertValueEqual(afterTerritory.territory(), 17, "Territory increases immediately");
                    test.assertValueEqual(afterTerritory.capacity(), 12, "Territory does not affect the worker cap");
                    test.assertFalse(townHall.clickMenuButton(player, territoryButton), "Another click at the displayed price cannot buy the next tier");
                    test.assertFalse(afterTerritory.choices().get(1).allowed(), "The next boundary would overlap the neighbour");
                    test.assertTrue(townHall.clickMenuButton(player, DetailsMenu.hallButton(2, afterTerritory)), "Buy two more admitted workers");
                    var afterWorkers = townHall.hallOptions().orElseThrow();
                    test.assertValueEqual(afterWorkers.territory(), 17, "Worker expansion does not change territory");
                    test.assertValueEqual(afterWorkers.capacity(), 14, "Worker capacity increases immediately");
                    test.assertValueEqual(residents.admittedCount(colony), 13, "The waiting golem is admitted");
                    test.assertValueEqual(residents.waitingCount(colony), 0, "The admitted golem leaves the queue");
                    test.assertValueEqual(afterWorkers.workforce().idle(), afterTerritory.workforce().idle() + 1,
                            "The newly admitted golem is now included among idle workers");
                    test.assertValueEqual(afterWorkers.workforce().working(), afterTerritory.workforce().working(),
                            "Admission does not change the number of golems doing work");
                    test.assertTrue(townHall.clickMenuButton(player, 0), "Open Trade after both purchases");
                    remaining[0] = (TradeMenu) player.containerMenu;
                    test.assertValueEqual(remaining[0].view().credits(), credits - 720, "The purchases charge exactly the displayed prices");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var restored = TownHallData.get(disk).at(level, origin);
                        test.assertValueEqual(restored.territory(), 17, "The expanded boundary survives a reload");
                        test.assertValueEqual(restored.workerCapacity(), 14, "The expanded capacity survives a reload");
                    }
                    TownHallData.get(level).remove(level, test.absolutePos(neighbourPos));
                })
                .thenWaitUntil(() -> {
                    remaining[0].broadcastChanges();
                    test.assertTrue(remaining[0].view().credits() >= 11025, "Further sales fund all remaining expansions. Balance "
                            + remaining[0].view().credits() + ", status " + hauler.diagnostic(level).state().getString());
                })
                .thenExecute(() -> {
                    long credits = remaining[0].view().credits();
                    var townHall = hall(test, player, hallPos);
                    for (int step = 0; step < 5; step++) {
                        var territory = townHall.hallOptions().orElseThrow();
                        test.assertTrue(townHall.clickMenuButton(player, DetailsMenu.hallButton(1, territory)), "Territory expansion can repeat");
                        var workers = townHall.hallOptions().orElseThrow();
                        test.assertTrue(townHall.clickMenuButton(player, DetailsMenu.hallButton(2, workers)), "Worker expansion can repeat");
                    }
                    var capped = townHall.hallOptions().orElseThrow();
                    test.assertValueEqual(capped.territory(), 27, "The default territory cap is 27 by 27");
                    test.assertValueEqual(capped.capacity(), 24, "The default worker cap is 24");
                    test.assertFalse(townHall.clickMenuButton(player, DetailsMenu.hallButton(1, capped)), "Territory cannot exceed its cap");
                    test.assertFalse(townHall.clickMenuButton(player, DetailsMenu.hallButton(2, capped)), "Worker capacity cannot exceed its cap");
                    test.assertTrue(townHall.clickMenuButton(player, 0), "Open the remaining balance");
                    test.assertValueEqual(((TradeMenu) player.containerMenu).view().credits(), credits - 11025,
                            "Repeated expansions charge their increasing prices exactly once");
                }).thenSucceed();
    }

    static void reload(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var player = player(test, "TradeReload");
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var mine = facility(test, MINE);
        var worker = recruit(test, player, STATUE);
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(mine, worker.getUUID()), "Staff the Mine");
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var rotary = ColoniesContent.ROTARY_BORER.get();
        var clay = BuiltInRegistries.ITEM.getKey(Items.CLAY);
        var diamond = BuiltInRegistries.ITEM.getKey(Items.DIAMOND);
        var custom = Identifier.fromNamespaceAndPath("clockwork_tests", "trade_goods");
        var base = new ArrayList<>(server.getPackRepository().getSelectedIds());
        var lower = "file/workplace-priority";
        var higher = "file/trade-reload";
        test.assertTrue(base.remove(lower) && base.remove(higher), "Both replacement packs are available");
        server.reloadResources(base).join();
        test.assertTrue(mine.mineMaterials(MineCatalog.get(server)).stream().anyMatch(material -> material.item() == Items.COAL),
                "Coal is in the bundled starter pool");
        var before = openTrade(test, player);
        test.assertTrue(before.view().products().stream().noneMatch(product -> product.item().equals(clay)), "Clay blocks are initially absent");
        test.assertTrue(before.view().products().stream().anyMatch(product -> product.item().equals(diamond) && product.credits() == 8),
                "The default diamond price is active");
        var packs = new ArrayList<>(base);
        packs.add(lower);
        server.reloadResources(packs).join();
        test.assertTrue(MineCatalog.get(server).quarry().stream().anyMatch(output -> output.item() == Items.COBBLESTONE),
                "An optional pack whose Quarry definition is inactive leaves that category available");
        test.assertTrue(MineCatalog.get(server).planting(FacilityKind.FARM, Items.WHEAT_SEEDS) != null,
                "A Mine replacement does not affect the Farm");

        packs.add(higher);
        server.reloadResources(packs).join();
        var active = MineCatalog.get(server);
        test.assertTrue(mine.mineMaterials(active).isEmpty(), "The top pack omits the entire starter pool");
        test.assertTrue(active.planting(FacilityKind.FARM, Items.SWEET_BERRIES) != null
                && active.planting(FacilityKind.FARM, Items.WHEAT_SEEDS) == null, "The Farm uses only the replacement planting list");
        test.assertTrue(active.planting(FacilityKind.LUMBERYARD, Items.DEAD_BUSH) != null
                && active.planting(FacilityKind.LUMBERYARD, Items.OAK_SAPLING) == null, "The Lumberyard uses only the replacement planting list");
        test.assertValueEqual(active.quarry().stream().map(MineCatalog.QuarryOutput::item).toList(),
                List.of(Items.DRIPSTONE_BLOCK), "The Quarry uses only its replacement list");
        test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(Items.CLAY_BALL)).isPresent()
                && ForgeCatalog.resolve(level, new ItemStack(Items.RAW_COPPER)).isEmpty(), "The Forge uses only the replacement processes");

        var enabled = openTrade(test, player);
        test.assertTrue(enabled.view().products().stream().anyMatch(product -> product.item().equals(clay) && !product.available()),
                "The new product is listed before the colony can make it");
        test.assertTrue(enabled.view().products().stream().anyMatch(product -> product.item().equals(diamond) && product.credits() == 11),
                "Trade prices still resolve by item ID");
        test.assertTrue(enabled.view().products().stream().anyMatch(product -> product.item().equals(custom) && product.credits() == 3),
                "A registered modded product can use its own price");
        test.assertTrue(enabled.view().products().stream().anyMatch(product -> product.item().equals(BuiltInRegistries.ITEM.getKey(Items.SLIME_BALL)))
                && enabled.view().products().stream().noneMatch(product -> product.item().equals(BuiltInRegistries.ITEM.getKey(Items.PORKCHOP))),
                "Trade sees the replacement Animal Pen outputs");

        mine.inventory().setItem(WorkplaceMenu.MINE_FIRST_MACHINE, new ItemStack(rotary));
        test.assertValueEqual(mine.mineMaterials(active).stream().map(MineCatalog.Material::item).collect(java.util.stream.Collectors.toSet()),
                Set.of(Items.CLAY, BuiltInRegistries.ITEM.getValue(custom)), "Mine does not merge other packs or namespaces");
        test.assertValueEqual(mine.mineMaterials(active).getFirst().weight(), 3, "The higher priority definition supplies the Clay weight");
        checkReplacementSync(test, active);
        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertValueEqual(menu.view().progress().nextThreshold(), 7, "The Mine uses the replacement upgrade threshold");
        focus(test, player, Items.CLAY);
        test.assertTrue(data.storeGoods(level, worker.getUUID(), mine, new ItemStack(Items.CLAY), 1),
                "The worker can store the replacement output");
        var equipped = openTrade(test, player);
        test.assertTrue(equipped.view().products().stream().anyMatch(product -> product.item().equals(clay) && product.available()),
                "The installed machine enables the new product");
        equipped.setCarried(new ItemStack(Items.CLAY));
        test.assertTrue(equipped.clickMenuButton(player, 0), "Select the new product");
        equipped.setCarried(ItemStack.EMPTY);

        var reversed = new ArrayList<>(base);
        reversed.add(higher);
        reversed.add(lower);
        server.reloadResources(reversed).join();
        var next = MineCatalog.get(server);
        var resolved = mine.mineMaterials(next);
        test.assertValueEqual(resolved.stream().map(MineCatalog.Material::item).toList(),
                List.of(Items.COPPER_INGOT, Items.CLAY, Items.FLINT), "Priority alone selects the complete Mine collection");
        test.assertValueEqual(resolved.get(1).weight(), 20, "Reordering the packs changes the chosen weight");
        test.assertTrue(next.planting(FacilityKind.FARM, Items.SWEET_BERRIES) != null
                && next.quarry().getFirst().item() == Items.DRIPSTONE_BLOCK, "An inactive or absent category does not replace a lower pack");

        server.reloadResources(base).join();
        var disabled = openTrade(test, player);
        test.assertTrue(disabled.view().products().stream().noneMatch(product -> product.item().equals(clay)), "Removing the pack removes the product");
        test.assertValueEqual(disabled.view().exports().getFirst().orElseThrow(), clay, "Existing exports remain visible for clearing");
        test.assertValueEqual(disabled.view().status(), 0, "An obsolete export cannot start a delivery");
        mine.outputs(level);
        test.assertTrue(mine.focuses().isEmpty(), "Unavailable production focus is cleared on the existing workplace");
        test.assertTrue(mine.inventory().getItem(WorkplaceMenu.MINE_FIRST_MACHINE).is(rotary), "Reload preserves the installed machine");
        test.assertTrue(mine.goodsContents().stream().anyMatch(stack -> stack.is(Items.CLAY)), "Reload preserves already produced Goods");
        test.succeed();
    }

    private static void checkReplacementSync(GameTestHelper test, MineCatalog catalog) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
        try {
            var sync = MineCatalog.class.getDeclaredField("sources");
            sync.setAccessible(true);
            MineCatalog.Sync.CODEC.encode(buffer, (MineCatalog.Sync) sync.get(catalog));
            var client = MineCatalog.Sync.CODEC.decode(buffer);
            test.assertValueEqual(client.quarryOutputs(), List.of(Items.DRIPSTONE_BLOCK), "JEI gets the replacement Quarry outputs");
            test.assertTrue(client.sources().stream().anyMatch(source -> source.output() == Items.CLAY)
                    && client.sources().stream().noneMatch(source -> source.output() == Items.COAL || source.output() == Items.FLINT),
                    "JEI gets only the winning Mine routes");
            test.assertValueEqual(client.plantings().size(), 2, "JEI gets only the replacement Farm and Lumberyard entries");
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        } finally {
            buffer.release();
        }
    }

    private static void assertSavedTrade(GameTestHelper test, java.util.UUID colony, long credits, Identifier product) {
        var server = test.getLevel().getServer();
        server.getDataStorage().saveAndJoin();
        var path = server.getWorldPath(LevelResource.ROOT).resolve("data/clockwork_colonies/workplaces.dat");
        try {
            var record = net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.create(8 * 1024 * 1024))
                    .getCompoundOrEmpty("data").getCompoundOrEmpty("trade").getCompoundOrEmpty(colony.toString());
            test.assertValueEqual(record.getLongOr("credits", -1), credits, "The merged logistics save contains the exact credits");
            test.assertValueEqual(record.getCompoundOrEmpty("exports").getStringOr("0", ""), product.toString(),
                    "The saved ghost slot points to the selected item");
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        }
    }

    private static TradeMenu openTrade(GameTestHelper test, MenuPlayer player) {
        var menu = hall(test, player, HALL);
        test.assertTrue(menu.clickMenuButton(player, 0), "Open Trade at the Town Hall");
        return (TradeMenu) player.containerMenu;
    }

    private static void assignHauler(GameTestHelper test, MenuPlayer player, BlockPos pos, java.util.UUID hauler) {
        standAt(test, player, pos);
        use(test, player, pos, ItemStack.EMPTY);
        var menu = (WarehouseMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.change(player, menu.view().revision(), 0, Optional.of(hauler)), "Assign the first hauler slot");
    }

    private static MenuPlayer player(GameTestHelper test, String name) {
        var player = new MenuPlayer(test.getLevel(), name);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return player;
    }

    static void teamAccess(GameTestHelper test) {
        var level = test.getLevel();
        var owner = ColonyAdvancementGameTests.connectPlayer(level, "TradeTeamOwner");
        var member = ColonyAdvancementGameTests.connectPlayer(level, "TradeTeamMember");
        var stranger = ColonyAdvancementGameTests.connectPlayer(level, "TradeTeamGuest");
        try {
            owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            member.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            stranger.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            ColonyAcceptanceTests.makeParty(owner, member);
            placeAt(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
            var memberHall = hall(test, member, HALL);
            test.assertTrue(memberHall.clickMenuButton(member, 0), "A teammate can open the shared Trade board");
            var trade = (TradeMenu) member.containerMenu;
            trade.setCarried(new ItemStack(Items.DIAMOND));
            test.assertTrue(trade.clickMenuButton(member, 0), "A teammate can configure a shared export");
            trade.setCarried(ItemStack.EMPTY);
            var guestHall = hall(test, stranger, HALL);
            test.assertTrue(guestHall.hallOptions().isEmpty(), "Outsiders cannot see or purchase the team's trade options");
            test.assertFalse(guestHall.clickMenuButton(stranger, 0), "A guest cannot send a direct trade request");
            var ownerHall = hall(test, owner, HALL);
            test.assertTrue(ownerHall.clickMenuButton(owner, 0), "The owner can also open Trade");
            var shared = (TradeMenu) owner.containerMenu;
            test.assertTrue(shared.view().exports().getFirst().isPresent(), "The owner sees the teammate's saved configuration");
        } finally {
            var players = level.getServer().getPlayerList();
            players.remove(owner);
            players.remove(member);
            players.remove(stranger);
        }
        test.succeed();
    }

    private static DetailsMenu hall(GameTestHelper test, net.minecraft.server.level.ServerPlayer player, BlockPos pos) {
        standAt(test, player, pos);
        use(test, player, pos, ItemStack.EMPTY);
        return (DetailsMenu) player.containerMenu;
    }

    private static void placeAt(GameTestHelper test, net.minecraft.server.level.ServerPlayer player, BlockPos pos, ItemStack item) {
        standAt(test, player, pos);
        place(test, player, pos, item);
    }

    private static void standAt(GameTestHelper test, net.minecraft.server.level.ServerPlayer player, BlockPos pos) {
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(pos.north())));
    }
}
