package net.sprocketgames.clockwork.test;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.HALL;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.MINE;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.STATUE;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.WAREHOUSE;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.place;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.recruit;

final class CargoMenuGameTests {
    private CargoMenuGameTests() {}

    static void inventory(GameTestHelper test) {
        var fixture = setup(test, MechanicalTrait.REINFORCED_CHASSIS);
        var player = fixture.player;
        var worker = fixture.worker;
        var menu = open(test, player, worker);
        var data = fixture.data;
        var id = worker.getUUID();
        test.assertValueEqual(menu.cargoSlots(), 4, "The profile exposes four storage positions");
        test.assertValueEqual(menu.cargoCapacity(), 16, "Reinforced Chassis increases the producer limit");
        player.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 64));
        menu.clicked(4, 0, ContainerInput.QUICK_MOVE, player);
        test.assertValueEqual(data.cargoCount(id), 16, "Shift-click cannot exceed the total rear hatch capacity");
        test.assertValueEqual(player.getInventory().getItem(9).getCount(), 48, "Shift-click keeps the excess in player inventory");
        click(menu, player, 0, 1);
        test.assertValueEqual(menu.getCarried().getCount(), 8, "Right-click splits a stack into the cursor");
        click(menu, player, 0, 1);
        test.assertValueEqual(data.cargoCount(id), 9, "Right-click places one item into the same stack");
        var stranger = new WorkplaceGameTests.MenuPlayer(test.getLevel(), "CargoVisitor");
        var readOnly = open(test, stranger, worker);
        test.assertFalse(readOnly.cargoEditable(), "A visitor can only inspect the cargo");
        test.assertValueEqual(readOnly.getSlot(0).getItem().getCount(), 9, "Visitors see the same real stack");
        click(readOnly, stranger, 0, 0);
        test.assertValueEqual(data.cargoCount(id), 9, "A visitor's click cannot move items");
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, player);
        test.assertTrue(data.cargoContents(id).isEmpty(), "An authorised player can shift-click cargo out");
        menu.setCarried(new ItemStack(Items.IRON_SWORD));
        click(menu, player, 2, 0);
        test.assertValueEqual(menu.getSlot(2).getItem().getCount(), 1, "An unstackable item keeps its native limit");
        test.assertTrue(menu.getSlot(0).getItem().isEmpty(), "Slots retain their positions across edits");
        test.assertTrue(data.assign(fixture.mine, id), "Assign the previously unassigned golem");
        var level = test.getLevel();
        level.getServer().getDataStorage().saveAndJoin();
        try (var saved = new SavedDataStorage(level.getServer().getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            test.assertValueEqual(ColoniesData.get(saved).cargoCount(id), 1, "Manual inventory survives save and reload");
        }
        worker.snapTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(4, 1, 5))));
        worker.freezeIntoMiniature(level);
        player.snapTo(Vec3.atBottomCenterOf(worker.blockPosition().north()));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        WorkplaceGameTests.use(test, player, new BlockPos(4, 1, 5), ItemStack.EMPTY);
        var frozen = (DetailsMenu) player.containerMenu;
        test.assertFalse(frozen.cargoEditable(), "A frozen worker's cargo is read-only");
        test.assertValueEqual(frozen.getSlot(2).getItem().getItem(), Items.IRON_SWORD, "The frozen profile shows retained cargo");
        test.succeed();
    }

    static void manualDelivery(GameTestHelper test) {
        var fixture = setup(test, MechanicalTrait.SMOOTH_GEARS);
        var level = test.getLevel();
        var data = fixture.data;
        var worker = fixture.worker;
        var player = fixture.player;
        var id = worker.getUUID();
        var warehouse = fixture.warehouse;
        test.assertTrue(data.assign(fixture.mine, id), "Assign the producer");
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
        var menu = open(test, player, worker);
        test.assertTrue(data.produce(level, id, new ItemStack(Items.COAL, 2)), "Seed two earned items");
        menu.broadcastChanges();
        test.assertValueEqual(menu.getSlot(0).getItem().getCount(), 2, "Production appears in the open menu");
        menu.setCarried(new ItemStack(Items.COAL, 3));
        click(menu, player, 0, 0);
        menu.setCarried(new ItemStack(Items.COBBLESTONE, 4));
        click(menu, player, 1, 0);
        for (int slot = 0; slot < 27; slot++) warehouse.inventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(worker.workWarning().isPresent(), "A full Warehouse warns the carrier");
                    test.assertValueEqual(data.cargoCount(id), 9, "A blocked deposit keeps earned and manual cargo");
                })
                .thenExecute(warehouse.inventory()::clearContent)
                .thenWaitUntil(() -> test.assertTrue(warehouse.inventory().countItem(Items.COAL) == 5
                                && warehouse.inventory().countItem(Items.COBBLESTONE) == 4,
                        "The producer physically delivers its partial mixed batch"))
                .thenExecute(() -> {
                    test.assertValueEqual(warehouse.experience(), 1L, "Mixed cargo earns XP for its legitimate delivery");
                    test.assertTrue(data.cargoContents(id).isEmpty(), "A finished delivery clears the inventory once");
                    var current = open(test, player, worker);
                    current.setCarried(new ItemStack(Items.COBBLESTONE, 3));
                    click(current, player, 0, 0);
                })
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.COBBLESTONE), 7,
                        "Manual-only cargo is delivered without waiting for production"))
                .thenExecute(() -> {
                    test.assertValueEqual(warehouse.experience(), 1L, "Manual-only delivery grants no Warehouse XP");
                    test.assertValueEqual(fixture.mine.experience(), 1L, "Loading cargo grants no producer XP");
                    test.assertValueEqual(worker.professionExperience(level, ClockworkColonies.id("mine")), 0,
                            "Loading cargo grants no profession XP");
                })
                .thenSucceed();
    }

    static void editDuringDelivery(GameTestHelper test) {
        var fixture = setup(test, MechanicalTrait.SMOOTH_GEARS);
        var worker = fixture.worker;
        var player = fixture.player;
        var id = worker.getUUID();
        var destination = ProducerWork.entrance(fixture.warehouse);
        test.assertTrue(fixture.data.assign(fixture.mine, id), "Assign a producer");
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.mine)));
        var menu = open(test, player, worker);
        menu.setCarried(new ItemStack(Items.COBBLESTONE, 3));
        click(menu, player, 0, 0);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(worker.getNavigation().getPath() != null
                                && destination.equals(worker.getNavigation().getPath().getTarget()),
                        "A small manual batch starts a real Warehouse route"))
                .thenExecute(() -> {
                    var open = open(test, player, worker);
                    click(open, player, 0, 0);
                    test.assertValueEqual(open.getCarried().getCount(), 3, "The owner can take the whole load in transit");
                    test.assertValueEqual(fixture.data.cargoCount(id), 0, "The removed items leave the real cargo immediately");
                })
                .thenWaitUntil(() -> test.assertTrue(worker.getNavigation().getPath() == null
                                || !destination.equals(worker.getNavigation().getPath().getTarget()),
                        "An empty delivery clears the Warehouse route"))
                .thenExecute(() -> {
                    var open = open(test, player, worker);
                    open.setCarried(new ItemStack(Items.GRANITE, 2));
                    click(open, player, 0, 0);
                })
                .thenWaitUntil(() -> test.assertTrue(worker.getNavigation().getPath() != null
                                && destination.equals(worker.getNavigation().getPath().getTarget()),
                        "The new load starts a fresh route"))
                .thenExecute(() -> {
                    var open = open(test, player, worker);
                    open.setCarried(new ItemStack(Items.DIORITE));
                    click(open, player, 1, 0);
                })
                .thenWaitUntil(() -> test.assertTrue(fixture.warehouse.inventory().countItem(Items.GRANITE) == 2
                                && fixture.warehouse.inventory().countItem(Items.DIORITE) == 1,
                        "Items added in transit arrive with the rest of the load"))
                .thenExecute(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COBBLESTONE), 0,
                        "The removed items were never duplicated into storage"))
                .thenSucceed();
    }

    static void hauler(GameTestHelper test) {
        var fixture = setup(test, MechanicalTrait.REINFORCED_CHASSIS);
        var level = test.getLevel();
        var player = fixture.player;
        var worker = fixture.worker;
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(fixture.warehouse)));
        player.snapTo(worker.position());
        WorkplaceGameTests.use(test, player, WAREHOUSE, ItemStack.EMPTY);
        var storage = (WarehouseMenu) player.containerMenu;
        storage.broadcastChanges();
        test.assertTrue(storage.change(player, storage.view().revision(), 0, Optional.of(worker.getUUID())), "Assign the Warehouse hauler");
        var menu = open(test, player, worker);
        test.assertValueEqual(menu.cargoCapacity(), 16, "A reinforced beginner hauler carries sixteen");
        var skill = ClockworkColonies.id("hauling");
        for (int xp = 0; xp < 100; xp++) worker.gainExperience(level, skill);
        menu.broadcastChanges();
        test.assertValueEqual(menu.cargoCapacity(), 28, "The same menu updates as the hauler's capacity increases");
        menu.setCarried(new ItemStack(Items.COBBLESTONE, 16));
        click(menu, player, 0, 0);
        menu.setCarried(new ItemStack(Items.COBBLESTONE, 16));
        click(menu, player, 1, 0);
        test.assertValueEqual(fixture.data.cargoCount(worker.getUUID()), 28, "The server enforces the hauler's aggregate limit");
        test.assertValueEqual(menu.getCarried().getCount(), 4, "Overfill leaves items in the cursor");
        test.startSequence().thenWaitUntil(() -> test.assertValueEqual(fixture.warehouse.inventory().countItem(Items.COBBLESTONE), 28,
                        "The hauler delivers all manually loaded cargo"))
                .thenExecute(() -> {
                    test.assertValueEqual(worker.professionExperience(level, skill), 100, "A manual trip grants no Hauling XP");
                    test.assertValueEqual(fixture.warehouse.experience(), 0L, "A manual hauler trip grants no Warehouse XP");
                }).thenSucceed();
    }

    private static void click(DetailsMenu menu, ServerPlayer player, int slot, int button) {
        menu.clicked(slot, button, ContainerInput.PICKUP, player);
    }

    private static DetailsMenu open(GameTestHelper test, ServerPlayer player, MiniatureGolem worker) {
        player.snapTo(worker.position());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.assertTrue(player.interactOn(worker, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction(), "Open the golem profile normally");
        return (DetailsMenu) player.containerMenu;
    }

    private static Fixture setup(GameTestHelper test, MechanicalTrait trait) {
        var level = test.getLevel();
        var player = new WorkplaceGameTests.MenuPlayer(level, "CargoOwner");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        return new Fixture(player, recruit(test, player, STATUE, trait), ColoniesData.get(level), mine, warehouse);
    }

    private record Fixture(WorkplaceGameTests.MenuPlayer player, MiniatureGolem worker, ColoniesData data,
                           ColoniesData.Facility mine, ColoniesData.Facility warehouse) {}
}
