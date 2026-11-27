package net.sprocketgames.clockwork.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.MiniatureBuildingItem;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.HALL;

final class PlacementGameTests {
    private PlacementGameTests() {}

    static void centeredPlacement(GameTestHelper test) {
        var target = new BlockPos(-10, -60, 20);
        test.assertValueEqual(MiniatureBuildingItem.centeredOrigin(target, -9.9, 20.9, 3, 3), target.north().west(),
                "The central block anchors an odd plot");
        test.assertValueEqual(MiniatureBuildingItem.centeredOrigin(target, -9.9, 20.9, 4, 4), target.west(2).north(),
                "An even plot snaps to the nearest block corner at negative coordinates");
        test.assertValueEqual(MiniatureBuildingItem.centeredOrigin(target, -9.1, 20.1, 2, 4), target.north(2),
                "Each axis of a rectangular footprint snaps independently");

        var level = test.getLevel();
        var owner = new WorkplaceGameTests.MenuPlayer(level, "ClockworkPlacementOwner");
        var visitor = new WorkplaceGameTests.MenuPlayer(level, "ClockworkPlacementVisitor");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        visitor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var hall = CoreContent.TOWN_HALL_ITEM.get();
        var hallHit = hit(test.absolutePos(HALL).below(), 0.25, 0.625);
        var hallPlacement = hall.placement(context(owner, hall, hallHit));
        test.assertValueEqual(hallPlacement.origin(), test.absolutePos(HALL.west()), "The near half shifts the 2x2 Town Hall west");
        test.assertTrue(hall.checkPlacement(context(owner, hall, hallHit), hallPlacement), "Town Hall preview can place");
        test.assertTrue(use(owner, hallHit), "The Town Hall lands on the preview position");
        test.assertBlockPresent(CoreContent.TOWN_HALL.get(), HALL.west());
        test.assertValueEqual(TownHallBlock.origin(test.absolutePos(HALL), test.getBlockState(HALL)), hallPlacement.origin(),
                "The Town Hall tiles link to the preview origin");

        var warehouse = ColoniesContent.WAREHOUSE_ITEM.get();
        var click = new BlockPos(7, 1, 6);
        var warehouseHit = hit(test.absolutePos(click).below(), 0.25, 0.25);
        var first = warehouse.placement(context(owner, warehouse, warehouseHit));
        for (var direction : Direction.Plane.HORIZONTAL) {
            owner.setYRot(direction.toYRot());
            var rotated = warehouse.placement(context(owner, warehouse, warehouseHit));
            test.assertValueEqual(rotated.origin(), first.origin(), "Rotating the square plot preserves its centre");
            test.assertValueEqual(rotated.state().getValue(BlockStateProperties.HORIZONTAL_FACING), direction.getOpposite(),
                    "The model uses the player's facing");
        }

        var corner = click.north().west();
        test.setBlock(corner.above(), Blocks.STONE);
        var place = context(owner, warehouse, warehouseHit);
        var plan = warehouse.placement(place);
        test.assertFalse(warehouse.checkPlacement(place, plan), "An obstructed corner blocks the preview");
        test.assertFalse(use(owner, warehouseHit), "The obstructed placement is also rejected");
        test.assertBlockPresent(Blocks.STONE, corner.above());
        test.setBlock(corner.above(), Blocks.AIR);
        test.setBlock(corner.below(), Blocks.OAK_LEAVES);
        test.assertFalse(warehouse.checkPlacement(place, plan), "A weak supporting block fails validation");
        test.assertFalse(use(owner, warehouseHit), "The weak foundation blocks placement");
        test.setBlock(corner.below(), Blocks.STONE);

        var visitorPlace = context(visitor, warehouse, warehouseHit);
        test.assertFalse(warehouse.checkPlacement(visitorPlace, warehouse.placement(visitorPlace)), "A visitor cannot place in another player's colony");
        test.assertFalse(use(visitor, warehouseHit), "The visitor's placement is rejected by the server");
        test.setBlock(click.below(), Blocks.HOPPER);
        owner.setShiftKeyDown(true);
        var mine = ColoniesContent.MINE_ITEM.get();
        var minePlace = context(owner, mine, warehouseHit);
        test.assertFalse(mine.checkPlacement(minePlace, mine.placement(minePlace)), "The hopper supports a Warehouse only");
        place = context(owner, warehouse, warehouseHit);
        test.assertTrue(warehouse.checkPlacement(place, plan), "The Warehouse preview accepts a hopper under a corner tile");
        test.assertTrue(use(owner, warehouseHit), "Sneak-clicking a hopper places the Warehouse from the shared plan");
        test.assertBlockPresent(ColoniesContent.WAREHOUSE.get(), corner);
        var facility = FacilityBlock.find(level, plan.origin(), level.getBlockState(plan.origin()));
        test.assertTrue(facility != null && facility.plot().origin().equals(plan.origin()), "The placed facility stores the preview origin");
        test.assertBlockProperty(corner, FacilityBlock.FACING, plan.state().getValue(FacilityBlock.FACING));
        test.assertFalse(warehouse.checkPlacement(place, plan), "A later operation cannot claim the same plot");
        test.assertBlockPresent(CoreContent.TOWN_HALL.get(), HALL.west());

        var hopper = (HopperBlockEntity) level.getBlockEntity(test.absolutePos(click.below()));
        facility.inventory().setItem(0, new ItemStack(Items.FLINT, 2));
        facility.inventory().setItem(1, new ItemStack(Items.FLINT, 3));
        owner.setShiftKeyDown(false);
        owner.snapTo(Vec3.atBottomCenterOf(test.absolutePos(click.south(2))));
        WorkplaceGameTests.use(test, owner, click, ItemStack.EMPTY);
        var menu = (WarehouseMenu) owner.containerMenu;
        int protectFirst = WarehouseMenu.lockButton(0, true);
        test.assertFalse(menu.clickMenuButton(visitor, protectFirst), "A visitor cannot change the lock");
        test.assertFalse(menu.clickMenuButton(owner, WarehouseMenu.lockButton(27, true)), "The player inventory has no locks");
        test.assertTrue(menu.clickMenuButton(owner, protectFirst) && menu.storageSlotLocked(0), "Lock the first storage slot");
        test.assertTrue(menu.clickMenuButton(owner, WarehouseMenu.lockButton(26, true)) && menu.storageSlotLocked(26),
                "An empty slot in the final row can be locked and its state syncs");

        menu.clicked(0, 0, ContainerInput.PICKUP, owner);
        test.assertValueEqual(menu.getCarried().getCount(), 2, "The player can pick up protected stock");
        menu.clicked(0, 0, ContainerInput.PICKUP, owner);
        var access = level.getCapability(Capabilities.Item.BLOCK, test.absolutePos(click), Direction.DOWN);
        test.assertTrue(access != null && access.getResource(0).isEmpty(), "Automation sees no stock in a locked slot");
        try (var transaction = Transaction.openRoot()) {
            var flint = ItemResource.of(Items.FLINT);
            test.assertValueEqual(access.extract(0, flint, 5, transaction), 0, "Slot-specific extraction skips locked stock");
            test.assertValueEqual(access.extract(flint, 5, transaction), 3, "Bulk extraction only pulls from the unlocked stack");
        }

        int toolSlot = 25;
        var pick = new ItemStack(Items.IRON_PICKAXE);
        pick.setDamageValue(42);
        test.assertTrue(menu.clickMenuButton(owner, WarehouseMenu.lockButton(toolSlot, true)), "Lock an empty pickaxe slot");
        test.assertTrue(menu.storageSlotReservation(toolSlot) == null, "An empty locked slot waits for its first item");
        menu.setCarried(pick);
        menu.clicked(toolSlot, 0, ContainerInput.PICKUP, owner);
        menu.broadcastChanges();
        test.assertTrue(menu.getCarried().isEmpty() && menu.view().reservations().containsKey(toolSlot),
                "Placing an item in an already locked slot syncs its new filter");
        menu.clicked(toolSlot, 0, ContainerInput.PICKUP, owner);
        test.assertTrue(menu.getCarried().is(Items.IRON_PICKAXE), "A player can take the last item from its reserved slot");
        menu.setCarried(new ItemStack(Items.STONE));
        menu.clicked(toolSlot, 0, ContainerInput.PICKUP, owner);
        test.assertTrue(menu.getCarried().is(Items.STONE) && facility.inventory().getItem(toolSlot).isEmpty(),
                "The empty reserved slot rejects other items from the menu");
        menu.setCarried(ItemStack.EMPTY);

        var replacement = new ItemStack(Items.IRON_PICKAXE);
        replacement.setDamageValue(8);
        replacement.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 1);
        var tool = ItemResource.of(replacement);
        var sideAccess = level.getCapability(Capabilities.Item.BLOCK, test.absolutePos(click), Direction.EAST);
        test.assertTrue(sideAccess != null && sideAccess.isValid(toolSlot, tool), "A side connection accepts damaged, enchanted picks of the same kind");
        test.assertFalse(sideAccess.isValid(toolSlot, ItemResource.of(Items.DIAMOND_PICKAXE)), "A different pickaxe type does not match");
        try (var transaction = Transaction.openRoot()) {
            test.assertValueEqual(sideAccess.insert(toolSlot, tool, 1, transaction), 1, "Slot-specific transfers can refill a reserve");
            test.assertValueEqual(sideAccess.extract(toolSlot, tool, 1, transaction), 0, "Slot-specific extraction remains blocked");
        }
        try (var transaction = Transaction.openRoot()) {
            test.assertValueEqual(access.insert(toolSlot, ItemResource.of(Items.STONE), 1, transaction), 0,
                    "External automation cannot put other items in the reserved slot");
            test.assertValueEqual(sideAccess.insert(tool, 1, transaction), 1, "Bulk transfers can refill the same reserve");
            test.assertTrue(facility.inventory().getItem(toolSlot).is(Items.IRON_PICKAXE),
                    "Bulk insertion fills the matching reserved slot before an ordinary empty slot");
            test.assertValueEqual(access.extract(tool, 1, transaction), 0, "The refilled slot blocks extraction");
            test.assertValueEqual(access.insert(tool, 4, transaction), 4, "Extra tools fill the normal slots");
            test.assertValueEqual(access.extract(tool, 5, transaction), 4, "Only the four unreserved tools can be extracted");
        }
        test.assertValueEqual(facility.inventory().countItem(Items.IRON_PICKAXE), 0, "An aborted transfer leaves all tool slots empty");

        try (var transaction = Transaction.openRoot()) {
            test.assertValueEqual(access.insert(26, ItemResource.of(Items.STONE), 1, transaction), 1,
                    "Automation can try a slot that is waiting for its first item");
        }
        test.assertTrue(menu.storageSlotReservation(26) == null, "A rolled-back insertion leaves no filter");
        try (var transaction = Transaction.openRoot()) {
            test.assertValueEqual(access.insert(26, ItemResource.of(Items.APPLE), 1, transaction), 1,
                    "Automation can place the first item in a locked slot");
            transaction.commit();
        }
        facility.inventory().removeItem(26, 1);
        test.assertFalse(access.isValid(26, ItemResource.of(Items.STONE)), "A committed insertion sets the filter even after the item is taken");
        test.assertTrue(access.isValid(26, ItemResource.of(Items.APPLE)), "Automation can refill the learned filter");

        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var loaded = ColoniesData.get(disk).facility(facility.id());
            test.assertTrue(loaded.warehouseSlotLocked(0) && loaded.warehouseSlotLocked(26) && !loaded.warehouseSlotLocked(1),
                    "Only selected slots stay locked after loading the saved Warehouse");
            test.assertTrue(loaded.inventory().getItem(toolSlot).isEmpty(), "The empty reserved slot survives reload");
            test.assertFalse(loaded.inventory().canPlaceItem(toolSlot, new ItemStack(Items.STONE)), "The saved filter still rejects other items");
            test.assertTrue(loaded.inventory().canPlaceItem(toolSlot, new ItemStack(Items.IRON_PICKAXE)), "It accepts the same item after reload");
            test.assertTrue(loaded.inventory().getItem(26).isEmpty(), "The slot remains empty after reload");
            test.assertFalse(loaded.inventory().canPlaceItem(26, new ItemStack(Items.STONE)), "A learned filter survives reload");
            test.assertTrue(loaded.inventory().canPlaceItem(26, new ItemStack(Items.APPLE)), "The first item still matches its filter");
        }
        test.setBlock(click.above(), Blocks.HOPPER);
        var feeder = (HopperBlockEntity) level.getBlockEntity(test.absolutePos(click.above()));
        feeder.setItem(0, replacement.copy());
        test.startSequence().thenExecuteAfter(35, () -> {
            test.assertBlockPresent(ColoniesContent.WAREHOUSE.get(), click);
            test.assertTrue(feeder.isEmpty(), "A hopper above the Warehouse pushes a replacement tool into it");
            test.assertTrue(ItemStack.isSameItemSameComponents(facility.inventory().getItem(toolSlot), replacement),
                    "The hopper fills the matching reserve and keeps the damage and enchantment");
            test.assertValueEqual(hopper.countItem(Items.IRON_PICKAXE), 0, "The hopper below cannot pull the reserved tool");
            test.assertValueEqual(hopper.countItem(Items.FLINT), 3, "The hopper extracts the unlocked stack from a corner tile");
            test.assertValueEqual(facility.inventory().countItem(Items.FLINT), 2, "The locked stack remains available");
            test.assertTrue(menu.clickMenuButton(owner, WarehouseMenu.lockButton(0, false)), "Unlock the slot");
            test.assertTrue(menu.clickMenuButton(owner, WarehouseMenu.lockButton(toolSlot, false)), "Unlock the tool slot");
            test.assertTrue(menu.getSlot(toolSlot).mayPlace(new ItemStack(Items.STONE)), "Unlocking clears the item filter");
        }).thenExecuteAfter(30, () -> {
            test.assertValueEqual(hopper.countItem(Items.FLINT), 5, "Unlocking restores hopper access");
        }).thenSucceed();
    }

    private static BlockHitResult hit(BlockPos ground, double x, double z) {
        return new BlockHitResult(Vec3.atLowerCornerOf(ground).add(x, 1, z), Direction.UP, ground, false);
    }

    private static BlockPlaceContext context(ServerPlayer player, MiniatureBuildingItem item, BlockHitResult hit) {
        var stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
    }

    private static boolean use(ServerPlayer player, BlockHitResult hit) {
        return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit).consumesAction();
    }
}
