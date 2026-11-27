package net.sprocketgames.clockwork.test;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.FacilityMarker;
import net.sprocketgames.clockwork.colonies.GrowthGeometry;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.Planting;
import net.sprocketgames.clockwork.colonies.ProducerLayout;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.CoreContent;

import static net.sprocketgames.clockwork.test.MineGameTests.completeLoads;
import static net.sprocketgames.clockwork.test.MineGameTests.useKit;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class ProducerProgressionGameTests {
    private static final BlockPos FARM = new BlockPos(5, 1, 4);
    private static final BlockPos YARD = new BlockPos(5, 1, 10);
    private static final BlockPos QUARRY = FARM;

    private ProducerProgressionGameTests() {
    }

    static void focusBudget(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "ClockworkFocusBudget");
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = workplace(test, QUARRY);
        var storage = workplace(test, WAREHOUSE);
        var worker = recruit(test, player, QUARRY.north());
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));
        standAt(test, player, QUARRY);
        use(test, player, QUARRY, new ItemStack(Items.IRON_PICKAXE));
        action(test, player, quarry, QUARRY, "assign", worker.getUUID());
        var data = ColoniesData.get(level);
        var menu = (WorkplaceMenu) player.containerMenu;
        test.assertValueEqual(menu.getSlot(1).x, ProducerLayout.RIGHT_SUPPLY_X, "Quarry TNT sits at the right edge");
        focus(test, player, Items.GRAVEL);
        focus(test, player, Items.STONE);
        test.assertValueEqual(quarry.focuses(), List.of(Items.STONE), "Level one holds one focus");
        completeLoads(test, data, worker.getUUID(), storage, 251);
        test.assertValueEqual(quarry.experience(), 250L, "A Quarry keeps producing at its XP cap");
        test.assertTrue(useKit(test, player, QUARRY, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get())), "Upgrade Quarry to Level 2");
        test.assertValueEqual(quarry.experience(), 0L, "Quarry XP resets");
        var quarryBlock = ColoniesContent.QUARRY.get();
        for (var tile : BlockPos.betweenClosed(QUARRY, QUARRY.offset(1, 0, 1))) {
            test.assertBlockProperty(tile, FacilityBlock.APPEARANCE, 2);
            test.assertTrue(FacilityBlock.find(level, test.absolutePos(tile), test.getBlockState(tile)) == quarry,
                    "An upgraded tile still resolves the same facility");
        }
        test.assertTrue(quarryBlock.kind().structure(2) != quarryBlock.kind().structure(1), "Quarry has authored Level 2 art");
        focus(test, player, Items.SAND);
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.GRANITE)), "A third focus is locked");
        var quarrying = ClockworkColonies.id("quarry");

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, quarrying), 4, "Four actual cycles"))
                .thenExecute(() -> {
                    var cargo = quarry.goodsContents();
                    test.assertValueEqual(cargo.stream().filter(stack -> stack.is(Items.STONE)).mapToInt(ItemStack::getCount).sum(),
                            2, "Two-focus budget yields two stone");
                    test.assertValueEqual(cargo.stream().filter(stack -> stack.is(Items.SAND)).mapToInt(ItemStack::getCount).sum(),
                            2, "Two-focus budget yields two sand");
                    test.assertValueEqual(storage.inventory().countItem(Items.STONE), 0, "The mixed batch remains below the trip threshold");
                    test.assertValueEqual(quarry.experience(), 4L, "Each selected resource takes one production cycle");
                    while (quarry.goodsCount() > 0) {
                        menu.broadcastChanges();
                        test.assertTrue(menu.takeGoods(player, menu.goods().revision(), 0), "Take the first batch before seeding workplace XP");
                    }
                    completeLoads(test, data, worker.getUUID(), storage, 746);
                    test.assertTrue(useKit(test, player, QUARRY, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get())), "Upgrade Quarry to Level 3");
                    test.assertBlockProperty(QUARRY, FacilityBlock.APPEARANCE, 3);
                    focus(test, player, Items.GRANITE);
                    test.assertValueEqual(quarry.focuses(), List.of(Items.STONE, Items.SAND, Items.GRANITE), "Level three exposes the third focus");
                    for (int practice = 4; practice < 104; practice++) {
                        worker.gainExperience(level, quarrying);
                    }
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, quarrying), 110, "Six more actual cycles"))
                .thenExecute(() -> {
                    var cargo = quarry.goodsContents();
                    // Cycle 105 doubles stone and cycle 110 doubles granite for this worker.
                    test.assertValueEqual(cargo.stream().filter(stack -> stack.is(Items.STONE)).mapToInt(ItemStack::getCount).sum(),
                            3, "The first skill bonus follows the stone focus");
                    test.assertValueEqual(cargo.stream().filter(stack -> stack.is(Items.SAND)).mapToInt(ItemStack::getCount).sum(),
                            2, "Sand takes exactly two cycles without a bonus");
                    test.assertValueEqual(cargo.stream().filter(stack -> stack.is(Items.GRANITE)).mapToInt(ItemStack::getCount).sum(),
                            3, "The second skill bonus follows the granite focus");
                    test.assertValueEqual(quarry.experience(), 0L, "Maximum level continues work without XP");
                    menu.broadcastChanges();
                    test.assertTrue(menu.selectFocus(player, menu.view().revision(), Optional.empty()), "Clear the selections");
                    test.assertTrue(quarry.focuses().isEmpty(), "The Quarry returns to Mixed");
                })
                .thenSucceed();
    }

    static void mixedPlanting(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "MixedFarm");
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = workplace(test, FARM);
        stockGrowerTool(farm);
        var farmer = recruit(test, player, FARM.north());
        var data = ColoniesData.get(level);
        standAt(test, player, FARM);
        use(test, player, FARM, new ItemStack(Items.CARROT));
        action(test, player, farm, FARM, "assign", farmer.getUUID());
        completeLoads(test, data, farmer.getUUID(), workplace(test, WAREHOUSE), 100);
        test.assertTrue(useKit(test, player, FARM, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get())), "Unlock second crop");
        use(test, player, FARM, new ItemStack(Items.WHEAT_SEEDS));
        farm.inventory().setItem(1, new ItemStack(Items.BONE_MEAL));
        test.startSequence().thenWaitUntil(() -> test.assertValueEqual(farm.experience(), 2L, "Two mixed harvests"))
                .thenExecute(() -> {
                    var cargo = farm.goodsContents();
                    test.assertTrue(cargo.stream().anyMatch(stack -> stack.is(Items.CARROT)), "One opportunity for the single-output input");
                    test.assertTrue(cargo.stream().anyMatch(stack -> stack.is(Items.WHEAT) || stack.is(Items.WHEAT_SEEDS)),
                            "One opportunity for the two-output input");
                }).thenSucceed();
    }

    static void dualPlanting(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "ClockworkDualPlanting");
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, YARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var farm = workplace(test, FARM);
        var yard = workplace(test, YARD);
        stockGrowerTool(farm);
        stockGrowerTool(yard);
        var storage = workplace(test, WAREHOUSE);
        var farmer = recruit(test, player, FARM.north());
        var logger = recruit(test, player, YARD.north());
        var data = ColoniesData.get(level);
        standAt(test, player, FARM);
        use(test, player, FARM, new ItemStack(Items.WHEAT_SEEDS));
        action(test, player, farm, FARM, "assign", farmer.getUUID());
        test.assertFalse(((WorkplaceMenu) player.containerMenu).getSlot(2).isActive(), "Level one Farm has one crop slot");
        completeLoads(test, data, farmer.getUUID(), storage, 100);
        var farmKit = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get());
        test.assertTrue(useKit(test, player, FARM, farmKit) && farmKit.isEmpty(), "The shared kit is consumed on the Farm");
        use(test, player, FARM, new ItemStack(Items.MELON_SEEDS));
        var farmMenu = (WorkplaceMenu) player.containerMenu;
        test.assertTrue(farmMenu.getSlot(2).isActive() && farm.inventory().getItem(2).is(Items.MELON_SEEDS), "The second crop uses the new slot");
        test.assertValueEqual(farmMenu.getSlot(2).x, ProducerLayout.MIDDLE_SUPPLY_X, "Crop 2 sits in the middle");
        test.assertValueEqual(farmMenu.getSlot(1).x, ProducerLayout.RIGHT_SUPPLY_X, "Farm bone meal sits at the right edge");
        focus(test, player, Items.WHEAT);
        focus(test, player, Items.MELON_SLICE);
        test.assertValueEqual(farmMenu.view().outputs().stream().map(WorkplaceView.Output::item).toList(),
                List.of(Items.WHEAT, Items.WHEAT_SEEDS, Items.MELON_SLICE, Items.MELON_SEEDS), "Both crops contribute outputs");

        standAt(test, player, YARD);
        use(test, player, YARD, new ItemStack(Items.OAK_SAPLING));
        action(test, player, yard, YARD, "assign", logger.getUUID());
        var yardMenuLevelOne = (WorkplaceMenu) player.containerMenu;
        test.assertFalse(yardMenuLevelOne.getSlot(1).isActive(), "Level one Lumberyard has one sapling slot");
        test.assertTrue(yardMenuLevelOne.getSlot(2).isActive(), "Level one Lumberyard already has the bone meal slot");
        test.assertValueEqual(yardMenuLevelOne.getSlot(2).x, ProducerLayout.RIGHT_SUPPLY_X, "Lumberyard bone meal sits at the right edge");
        completeLoads(test, data, logger.getUUID(), storage, 100);
        var yardKit = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get());
        test.assertTrue(useKit(test, player, YARD, yardKit), "The shared kit upgrades the Lumberyard to Level 2");
        use(test, player, YARD, new ItemStack(Items.CHERRY_SAPLING));
        focus(test, player, Items.OAK_LOG);
        focus(test, player, Items.CHERRY_LOG);
        test.assertValueEqual(yard.focuses(), List.of(Items.OAK_LOG, Items.CHERRY_LOG), "The two tree types have distinct focuses");

        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(storage.inventory().countItem(Items.WHEAT) > 0 && storage.inventory().countItem(Items.MELON_SLICE) > 0,
                            "One farmer produces both selected crops");
                    test.assertTrue(storage.inventory().countItem(Items.OAK_LOG) > 0 && storage.inventory().countItem(Items.CHERRY_LOG) > 0,
                            "One lumberjack produces both selected logs");
                })
                .thenExecute(() -> {
                    assertPlanting(test, FARM, "minecraft:wheat_seeds", "minecraft:melon_seeds");
                    assertPlanting(test, YARD, "minecraft:oak_sapling", "minecraft:cherry_sapling");
                    test.assertTrue(farm.experience() > 0 && yard.experience() > 0, "Both facilities earn XP from real harvests");
                    if (data.cargoCount(logger.getUUID()) > 0) {
                        test.assertTrue(data.deposit(logger.getUUID(), storage), "Clear the current batch before seeding facility XP");
                    }
                    completeLoads(test, data, logger.getUUID(), storage, 300);
                    test.assertTrue(useKit(test, player, YARD, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get())),
                            "Upgrade Lumberyard to Level 3");
                    focus(test, player, Items.STICK);
                    test.assertValueEqual(yard.focuses().size(), 3, "Two saplings can supply three focuses");
                    var yardMenu = (WorkplaceMenu) player.containerMenu;
                    test.assertValueEqual(yard.inventory().getContainerSize(), 4, "Two saplings, bone meal and an axe fit the Lumberyard");
                    test.assertFalse(yardMenu.getSlot(2).mayPlace(new ItemStack(Items.OAK_SAPLING)), "Bone meal is not a third sapling slot");
                    yardMenu.clicked(1, 0, ContainerInput.PICKUP, player);
                    test.assertValueEqual(yard.focuses(), List.of(Items.OAK_LOG, Items.STICK), "Removing a sapling prunes only its unavailable focus");
                })
                .thenSucceed();
    }

    static void vanillaSaplings(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "ClockworkSaplings");
        place(test, player, YARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        standAt(test, player, YARD);
        var yard = workplace(test, YARD);
        var spots = GrowthGeometry.plantingSpots(FacilityKind.LUMBERYARD);
        int accepted = 0;
        var excluded = List.of(Items.MANGROVE_PROPAGULE, Items.AZALEA, Items.FLOWERING_AZALEA);
        for (var holder : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.SAPLINGS)) {
            var item = holder.value();
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("minecraft") || excluded.contains(item)) {
                continue;
            }
            var supply = new ItemStack(item, 2);
            use(test, player, YARD, supply);
            test.assertValueEqual(supply.getCount(), 1, "Right-click stocks one " + id);
            test.assertTrue(yard.inventory().getItem(0).is(item), "Lumberyard stores " + id);
            var menu = (WorkplaceMenu) player.containerMenu;
            test.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(item)), "The planting slot accepts " + id);
            var planting = MineCatalog.get(level.getServer()).planting(FacilityKind.LUMBERYARD, item);
            test.assertValueEqual(yard.outputs(level).stream().map(WorkplaceView.Output::item).toList(),
                    planting.outputs().stream().map(Planting.Output::item).toList(), "The output list follows the planted tree");
            assertPlanting(test, YARD, id.toString(), "");
            var appearance = planting.appearance();
            var tree = appearance.tree().orElseThrow();
            var seeds = GrowthGeometry.blocks(spots, appearance, 0, GrowthGeometry.Plot.ALL);
            var mature = GrowthGeometry.blocks(spots, appearance, 3, GrowthGeometry.Plot.ALL);
            for (var spot : spots) {
                test.assertTrue(seeds.get(spot).is(appearance.plant()), "The sapling is visible at each planting spot");
                test.assertTrue(mature.get(spot).is(tree.log()), "The grown tree uses the matching log");
            }
            test.assertTrue(mature.values().stream().anyMatch(state -> state.is(tree.leaves())), "The mature tree has species foliage");
            menu.clicked(0, 0, ContainerInput.PICKUP, player);
            test.assertTrue(menu.getCarried().is(item) && yard.inventory().getItem(0).isEmpty(), "The sapling can be taken back");
            menu.setCarried(ItemStack.EMPTY);
            accepted++;
        }
        test.assertValueEqual(accepted, 8, "All eight regular vanilla tree saplings have been exercised");

        use(test, player, YARD, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        var target = test.absolutePos(YARD);
        var hit = new BlockHitResult(target.getCenter(), Direction.UP, target, false);
        for (var item : excluded) {
            var supply = new ItemStack(item, 2);
            test.assertFalse(menu.getSlot(0).mayPlace(supply), "Lumberyard slot refuses " + item);
            player.setItemInHand(InteractionHand.MAIN_HAND, supply);
            player.gameMode.useItemOn(player, level, supply, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(supply.getCount() == 2 && yard.inventory().getItem(0).isEmpty(),
                    "Right-click leaves the unsupported planting item in hand");
        }
        test.succeed();
    }

    static void vanillaCrops(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "ClockworkCrops");
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        standAt(test, player, FARM);
        var farm = workplace(test, FARM);
        var spots = GrowthGeometry.plantingSpots(FacilityKind.FARM);
        test.assertValueEqual(spots.size(), 32, "The new Farm has 32 plantable squares");
        test.assertValueEqual(GrowthGeometry.plantingSpots(FacilityKind.FARM, 2), spots,
                "The Level 2 Farm uses the smaller planted area");
        test.assertValueEqual(GrowthGeometry.plantingSpots(FacilityKind.FARM, 3), spots,
                "The Level 3 Farm uses the smaller planted area");
        var supported = new HashSet<Block>();
        for (var crop : MineCatalog.get(level.getServer()).plantings()) {
            var appearance = crop.appearance();
            if (appearance.workplace() != FacilityKind.FARM || crop.input() == Items.FERN) {
                continue;
            }
            var id = BuiltInRegistries.ITEM.getKey(crop.input()).toString();
            supported.add(appearance.plant());
            var supply = new ItemStack(crop.input(), 2);
            use(test, player, FARM, supply);
            test.assertValueEqual(supply.getCount(), 1, "Right-click stocks one " + id);
            var menu = (WorkplaceMenu) player.containerMenu;
            test.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(crop.input())), "The crop slot accepts " + id);
            test.assertTrue(farm.inventory().getItem(0).is(crop.input()), "Farm stores " + id);
            test.assertValueEqual(farm.outputs(level).stream().map(WorkplaceView.Output::item).toList(), crop.outputs().stream().map(Planting.Output::item).toList(),
                    "The selected crop supplies its outputs");
            assertPlanting(test, FARM, id, "");
            var seeds = GrowthGeometry.blocks(spots, appearance, 0, GrowthGeometry.Plot.ALL);
            var mature = GrowthGeometry.blocks(spots, appearance, Planting.GROWTH_STEPS, GrowthGeometry.Plot.ALL);
            test.assertTrue(seeds.values().stream().anyMatch(state -> state.is(appearance.plant())), "The planting is visible for " + id);
            test.assertFalse(seeds.equals(mature), "The mature display differs for " + id);
            if (crop.input() == Items.MELON_SEEDS || crop.input() == Items.PUMPKIN_SEEDS) {
                var fruit = crop.input() == Items.MELON_SEEDS ? Blocks.MELON : Blocks.PUMPKIN;
                var bed = GrowthGeometry.blocks(spots, appearance, Planting.GROWTH_STEPS, GrowthGeometry.Plot.FIRST);
                test.assertTrue(bed.values().stream().anyMatch(state -> state.is(fruit)), "A mature stem has fruit");
                test.assertTrue(bed.keySet().stream().allMatch(pos -> pos.getX() >= 6), "Stem and fruit share the first bed");
            }
            menu.clicked(0, 0, ContainerInput.PICKUP, player);
            test.assertTrue(menu.getCarried().is(crop.input()) && farm.inventory().getItem(0).isEmpty(), "The crop can be taken back");
            menu.setCarried(ItemStack.EMPTY);
        }
        var expected = new HashSet<Block>();
        expected.add(Blocks.SUGAR_CANE);
        for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.CROPS)) {
            if (BuiltInRegistries.BLOCK.getKey(holder.value()).getNamespace().equals("minecraft")) {
                expected.add(holder.value());
            }
        }
        test.assertValueEqual(supported, expected, "The Farm supports the vanilla farmland crops and sugar cane");
        var menu = (WorkplaceMenu) player.containerMenu;
        for (var excluded : List.of(Items.CACTUS, Items.BAMBOO, Items.KELP, Items.BROWN_MUSHROOM, Items.RED_MUSHROOM,
                Items.SWEET_BERRIES, Items.GLOW_BERRIES, Items.CHORUS_FLOWER, Items.COCOA_BEANS, Items.NETHER_WART)) {
            test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(excluded)), "The crop slot rejects " + excluded);
        }
        farm.inventory().setItem(0, new ItemStack(Items.NETHER_WART));
        test.assertTrue(farm.outputs(level).isEmpty(), "Previously stocked unsupported crops have no outputs");
        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().is(Items.NETHER_WART), "Previously stocked crops can be recovered");
        test.succeed();
    }

    static void configuredQuarry(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "PackQuarry");
        place(test, player, QUARRY, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var quarry = workplace(test, QUARRY);
        var worker = recruit(test, player, QUARRY.north());
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));
        standAt(test, player, QUARRY);
        use(test, player, QUARRY, new ItemStack(Items.STONE_PICKAXE));
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        var output = menu.view().outputs().stream().filter(entry -> entry.item() == Items.POLISHED_TUFF).findFirst().orElseThrow();
        test.assertFalse(output.usable(), "The configured output shows as blocked with a stone pickaxe");
        test.assertValueEqual(output.requiredTool(), Optional.of(Items.DIAMOND_PICKAXE), "The menu uses the configured block's tier");
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.POLISHED_TUFF)),
                "The server rejects focus with the wrong pickaxe");

        menu.clicked(0, 0, ContainerInput.PICKUP, player);
        menu.setCarried(ItemStack.EMPTY);
        use(test, player, QUARRY, new ItemStack(Items.DIAMOND_PICKAXE));
        action(test, player, quarry, QUARRY, "assign", worker.getUUID());
        focus(test, player, Items.POLISHED_TUFF);
        test.assertValueEqual(quarry.focuses(), List.of(Items.POLISHED_TUFF), "The Quarry can focus a data-pack output");

        var outputs = MineCatalog.get(level.getServer()).quarry().stream().map(MineCatalog.QuarryOutput::item).toList();
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            MineCatalog.Sync.CODEC.encode(buffer, new MineCatalog.Sync(List.of(), List.of(), outputs));
            test.assertValueEqual(MineCatalog.Sync.CODEC.decode(buffer).quarryOutputs(), outputs, "JEI receives the server's output list");
        } finally {
            buffer.release();
        }

        var data = ColoniesData.get(level);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                quarry.goodsContents().stream().anyMatch(stack -> stack.is(Items.POLISHED_TUFF)),
                "The worker produces the configured material with the right pickaxe")).thenSucceed();
    }

    static void configuredPlantings(GameTestHelper test) {
        var level = test.getLevel();
        var player = playerWithStorage(test, "PackGrowers");
        place(test, player, FARM, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, YARD, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var farm = workplace(test, FARM);
        var yard = workplace(test, YARD);
        stockGrowerTool(farm);
        stockGrowerTool(yard);
        var catalog = MineCatalog.get(level.getServer());
        var crop = catalog.planting(FacilityKind.FARM, Items.FERN);
        var tree = catalog.planting(FacilityKind.LUMBERYARD, Items.DEAD_BUSH);
        test.assertTrue(crop != null && tree != null, "The data pack adds a new input to each grower");
        test.assertTrue(catalog.planting(FacilityKind.FARM, Items.DEAD_BUSH) == null, "Tree belongs in the Lumberyard");

        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            var packet = new MineCatalog.Sync(List.of(), List.of(crop, tree), List.of());
            MineCatalog.Sync.CODEC.encode(buffer, packet);
            test.assertValueEqual(MineCatalog.Sync.CODEC.decode(buffer), packet, "The client receives the same definitions");
        } finally {
            buffer.release();
        }

        standAt(test, player, YARD);
        use(test, player, YARD, new ItemStack(Items.DEAD_BUSH));
        var yardMenu = (WorkplaceMenu) player.containerMenu;
        test.assertTrue(yardMenu.getSlot(0).mayPlace(new ItemStack(Items.DEAD_BUSH)), "Yard menu accepts the configured sapling");
        test.assertValueEqual(yard.outputs(level).stream().map(WorkplaceView.Output::item).toList(), List.of(Items.WARPED_STEM),
                "Yard lists the configured harvest");
        assertPlanting(test, YARD, "minecraft:dead_bush", "");
        var treeBlocks = GrowthGeometry.blocks(GrowthGeometry.plantingSpots(FacilityKind.LUMBERYARD),
                tree.appearance(), 3, GrowthGeometry.Plot.ALL);
        test.assertTrue(treeBlocks.values().stream().anyMatch(state -> state.is(Blocks.STRIPPED_WARPED_STEM)),
                "Tree appearance uses the configured trunk instead of a harvest item");
        test.assertTrue(treeBlocks.values().stream().anyMatch(state -> state.is(Blocks.WARPED_WART_BLOCK)),
                "Tree appearance uses the configured leaves");
        var logger = recruit(test, player, YARD.north());
        logger.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(yard)));
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(yard, logger.getUUID()), "Assign the logger");

        standAt(test, player, FARM);
        use(test, player, FARM, new ItemStack(Items.FERN));
        var farmMenu = (WorkplaceMenu) player.containerMenu;
        test.assertTrue(farmMenu.getSlot(0).mayPlace(new ItemStack(Items.FERN)), "Farm menu accepts the configured seed");
        test.assertValueEqual(farm.outputs(level).stream().map(WorkplaceView.Output::item).toList(),
                List.of(Items.SWEET_BERRIES, Items.GLOW_BERRIES), "Farm lists both configured outputs");
        assertPlanting(test, FARM, "minecraft:fern", "");
        var cropBlocks = GrowthGeometry.blocks(GrowthGeometry.plantingSpots(FacilityKind.FARM),
                crop.appearance(), Planting.GROWTH_STEPS, GrowthGeometry.Plot.ALL);
        test.assertTrue(cropBlocks.values().stream().allMatch(state -> state.is(Blocks.SWEET_BERRY_BUSH)
                        && state.getValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE) == 3) && !cropBlocks.isEmpty(),
                "The generic integer age property reaches maturity");
        var farmer = recruit(test, player, FARM.north());
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        test.assertTrue(data.assign(farm, farmer.getUUID()), "Assign the farmer");
        farmMenu.broadcastChanges();
        test.assertTrue(farmMenu.selectFocus(player, farmMenu.view().revision(), Optional.of(Items.GLOW_BERRIES)),
                "A pack-defined output can be focused");

        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(yard.goodsContents().stream().anyMatch(stack -> stack.is(Items.WARPED_STEM)),
                    "The logger harvests the configured tree");
            test.assertTrue(farm.goodsContents().stream().anyMatch(stack -> stack.is(Items.GLOW_BERRIES)),
                    "The farmer harvests the configured focus");
        }).thenSucceed();
    }

    private static MenuPlayer playerWithStorage(GameTestHelper test, String name) {
        var player = new MenuPlayer(test.getLevel(), name);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        return player;
    }

    private static ColoniesData.Facility workplace(GameTestHelper test, BlockPos pos) {
        return FacilityBlock.find(test.getLevel(), test.absolutePos(pos), test.getBlockState(pos));
    }

    private static void standAt(GameTestHelper test, MenuPlayer player, BlockPos pos) {
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(pos.north())));
    }

    private static void assertPlanting(GameTestHelper test, BlockPos pos, String primary, String secondary) {
        var marker = (FacilityMarker) test.getLevel().getBlockEntity(test.absolutePos(pos));
        var tag = marker.getUpdateTag(test.getLevel().registryAccess());
        test.assertValueEqual(tag.getStringOr("planting_input", ""), primary, "Primary planting reaches the renderer");
        test.assertValueEqual(tag.getStringOr("second_planting_input", ""), secondary, "Secondary planting reaches the renderer");
    }
}
