package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.MinerWork;
import net.sprocketgames.clockwork.colonies.ProducerLayout;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.CoreContent;
import net.neoforged.neoforge.common.util.FakePlayer;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class MineGameTests {
    private static final int FIRST_MACHINE = WorkplaceMenu.MINE_FIRST_MACHINE;

    private MineGameTests() {
    }

    static void equipment(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var player = new MenuPlayer(level, "ClockworkMachines");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        var plot = mine.plot();
        var worker = recruit(test, player, STATUE);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
        use(test, player, MINE, new ItemStack(Items.IRON_PICKAXE));
        use(test, player, MINE, new ItemStack(Items.TNT, 3));
        action(test, player, mine, "assign", worker.getUUID());
        var menu = (WorkplaceMenu) player.containerMenu;
        var catalog = MineCatalog.get(server);
        var rotary = ColoniesContent.ROTARY_BORER.get();
        var percussion = ColoniesContent.PERCUSSION_DRILL.get();
        var precision = ColoniesContent.PRECISION_CORE_DRILL.get();

        test.assertValueEqual(mine.level(), 1, "Older and new Mines begin at level one");
        test.assertTrue(menu.getSlot(FIRST_MACHINE).isActive() && !menu.getSlot(FIRST_MACHINE + 1).isActive(), "Only one slot starts open");
        test.assertValueEqual(menu.getSlot(1).x, ProducerLayout.RIGHT_SUPPLY_X, "Mine TNT sits at the right edge");
        test.assertValueEqual(menu.getSlot(FIRST_MACHINE + 1).x, ProducerLayout.MIDDLE_SUPPLY_X, "Equipment is centered");
        expectOutputs(test, menu);
        clickWith(menu, player, FIRST_MACHINE + 1, new ItemStack(rotary));
        test.assertTrue(mine.inventory().getItem(FIRST_MACHINE + 1).isEmpty() && menu.getCarried().is(rotary),
                "The server refuses insertion into a locked equipment slot");
        clickWith(menu, player, FIRST_MACHINE, new ItemStack(Items.TNT));
        test.assertTrue(mine.inventory().getItem(FIRST_MACHINE).isEmpty(), "TNT is not equipment");

        clickWith(menu, player, FIRST_MACHINE, new ItemStack(rotary, 2));
        test.assertValueEqual(menu.getCarried().getCount(), 1, "Each open slot takes exactly one machine");
        expectOutputs(test, menu, Items.RAW_IRON, Items.RAW_GOLD);
        clickWith(menu, player, 0, new ItemStack(Items.STONE_PICKAXE));
        var blockedGold = menu.view().outputs().stream().filter(output -> output.item() == Items.RAW_GOLD).findFirst().orElseThrow();
        test.assertTrue(!blockedGold.usable() && blockedGold.requiredTool().equals(Optional.of(Items.IRON_PICKAXE)),
                "Raw gold remains visible and identifies the minimum pickaxe");
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.RAW_GOLD)),
                "An under-tier pickaxe cannot focus a blocked output");
        clickWith(menu, player, 0, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(menu.view().outputs().stream().anyMatch(output -> output.item() == Items.RAW_GOLD && output.usable()),
                "Installing the right pickaxe enables the output");
        clickWith(menu, player, FIRST_MACHINE, new ItemStack(percussion));
        expectOutputs(test, menu, Items.REDSTONE, Items.LAPIS_LAZULI, Items.AMETHYST_SHARD);
        clickWith(menu, player, FIRST_MACHINE, new ItemStack(precision));
        expectOutputs(test, menu, Items.DIAMOND, Items.EMERALD);
        focus(test, player, Items.EMERALD);
        int focusedRevision = menu.view().revision();
        clickWith(menu, player, FIRST_MACHINE, ItemStack.EMPTY);
        test.assertTrue(mine.focuses().isEmpty(), "Removing the only emerald source returns the Mine to Mixed");
        test.assertFalse(menu.selectFocus(player, focusedRevision, Optional.of(Items.EMERALD)), "The old focus action is rejected");

        clickWith(menu, player, FIRST_MACHINE, new ItemStack(Items.BRUSH));
        expectOutputs(test, menu, Items.FLINT);
        var copper = mine.mineMaterials(catalog).stream().filter(material -> material.item() == Items.RAW_COPPER).findFirst().orElseThrow();
        test.assertValueEqual(copper.weight(), 20, "A datapack-defined machine changes the pool without duplicating overlapping outputs");
        test.assertFalse(catalog.accepts(Items.STICK), "A group with an absent dependency is skipped");
        clickWith(menu, player, FIRST_MACHINE, new ItemStack(rotary));

        focus(test, player, Items.RAW_GOLD);
        var kitTwo = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get(), 2);
        var kitThree = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get());
        test.assertFalse(useKit(test, player, MINE, kitThree), "A Level 1 Mine rejects a Level 3 kit");
        test.assertValueEqual(kitThree.getCount(), 1, "A wrong-level kit is preserved");
        test.assertFalse(useKit(test, player, MINE, kitTwo), "A kit cannot upgrade a Mine with insufficient XP");
        test.assertValueEqual(kitTwo.getCount(), 2, "A premature kit use preserves the stack");
        var data = ColoniesData.get(level);
        test.assertFalse(data.produce(level, worker.getUUID(), ItemStack.EMPTY), "An empty load cannot count as production");
        assertProgress(test, menu, 0, 250, 0, false);
        completeLoads(test, data, worker.getUUID(), warehouse, 125);
        assertProgress(test, menu, 125, 250, 0.5, false);
        completeLoads(test, data, worker.getUUID(), warehouse, 130);
        assertProgress(test, menu, 250, 250, 1, true);
        test.assertValueEqual(warehouse.inventory().countItem(Items.RAW_GOLD), 255, "Loads continue past the XP cap");
        test.assertValueEqual(mine.level(), 1, "Reaching the threshold does not upgrade automatically");

        var stranger = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ClockworkStranger"));
        stranger.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        test.assertFalse(useKit(test, stranger, MINE, kitTwo), "A stranger cannot upgrade another colony's Mine");
        test.assertValueEqual(kitTwo.getCount(), 2, "A denied interaction consumes nothing");
        var otherRequest = new FakePlayer(level, player.getGameProfile());
        otherRequest.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var secondKit = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get());
        test.assertBlockPresent(Blocks.AIR, MINE.east());
        test.assertTrue(useKit(test, player, MINE, kitTwo), "An eligible kit works on the one-block Mine");
        test.assertValueEqual(kitTwo.getCount(), 1, "Survival consumes one kit");
        test.assertFalse(useKit(test, otherRequest, MINE, secondKit), "Another authorised request in the same tick cannot repeat the upgrade");
        test.assertValueEqual(secondKit.getCount(), 1, "The duplicate request preserves its kit");
        test.assertValueEqual(mine.focuses(), List.of(Items.RAW_GOLD), "The upgrade preserves production focus");
        test.assertTrue(mine.inventory().getItem(FIRST_MACHINE).is(rotary)
                && mine.inventory().getItem(0).is(Items.IRON_PICKAXE)
                && mine.inventory().getItem(1).getCount() == 3, "The upgrade preserves the machine, pickaxe and TNT");
        assertProgress(test, menu, 0, 750, 0, false);
        test.assertTrue(menu.getSlot(FIRST_MACHINE + 1).isActive() && !menu.getSlot(FIRST_MACHINE + 2).isActive(), "Level two opens exactly the second slot");
        clickWith(menu, player, FIRST_MACHINE + 1, new ItemStack(percussion));
        expectOutputs(test, menu, Items.RAW_IRON, Items.RAW_GOLD, Items.REDSTONE, Items.LAPIS_LAZULI, Items.AMETHYST_SHARD);

        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        test.assertFalse(useKit(test, player, MINE, kitThree), "Creative also needs enough XP");
        completeLoads(test, data, worker.getUUID(), warehouse, 30);
        assertProgress(test, menu, 30, 750, 30.0 / 750, false);
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            test.assertValueEqual(ColoniesData.get(disk).facility(mine.id()).experience(), 30L, "Level progress survives disk reload");
        }
        completeLoads(test, data, worker.getUUID(), warehouse, 721);
        assertProgress(test, menu, 750, 750, 1, true);
        test.assertTrue(useKit(test, player, MINE, kitThree), "The eligible Level 3 kit unlocks the third slot");
        test.assertValueEqual(kitThree.getCount(), 1, "Creative retains its kit");
        test.assertFalse(useKit(test, player, MINE, kitThree), "Maximum-level Mines reject further upgrades");
        test.assertValueEqual(kitThree.getCount(), 1, "A max-level rejection leaves the kit intact");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        completeLoads(test, data, worker.getUUID(), warehouse, 1);
        assertProgress(test, menu, 0, 0, 1, false);
        test.assertTrue(menu.view().progress().isMaxLevel(), "Level 3 reports maximum level");
        menu.getSlot(menu.slots.size() - 1).set(new ItemStack(precision));
        menu.clicked(menu.slots.size() - 1, 0, ContainerInput.QUICK_MOVE, player);
        test.assertTrue(mine.inventory().getItem(FIRST_MACHINE + 2).is(precision), "Shift-click installs into the open third slot");
        expectOutputs(test, menu, Items.RAW_IRON, Items.RAW_GOLD, Items.REDSTONE, Items.LAPIS_LAZULI, Items.AMETHYST_SHARD,
                Items.DIAMOND, Items.EMERALD);
        focus(test, player, Items.EMERALD);
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.NETHERITE_INGOT)), "A crafted focus packet cannot grant a new resource");
        test.assertValueEqual(mine.worker(), worker.getUUID(), "Upgrading keeps the assigned worker");
        test.assertValueEqual(mine.plot(), plot, "Upgrading keeps the plot, location and facing");
        roundTripMenu(test, menu, player);

        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var reloaded = ColoniesData.get(disk).facility(mine.id());
            test.assertValueEqual(reloaded.level(), 3, "Mine level survives disk reload");
            test.assertValueEqual(reloaded.experience(), 0L, "A max-level Mine saves zero upgrade XP");
            test.assertValueEqual(reloaded.plot(), plot, "The same Mine identity and plot survive disk reload");
            test.assertTrue(reloaded.inventory().getItem(FIRST_MACHINE).is(rotary)
                    && reloaded.inventory().getItem(FIRST_MACHINE + 1).is(percussion)
                    && reloaded.inventory().getItem(FIRST_MACHINE + 2).is(precision), "Each installed machine stays in its slot");
            test.assertValueEqual(reloaded.focuses(), List.of(Items.RAW_GOLD, Items.EMERALD), "Both production focuses survive disk reload");
        }
        action(test, player, mine, "release", null);
        var replacement = recruit(test, player, STATUE.south());
        action(test, player, mine, "assign", replacement.getUUID());
        test.assertValueEqual(mine.experience(), 0L, "Replacing the worker leaves the max-level XP state intact");

        var original = test.absolutePos(MINE);
        test.assertTrue(player.gameMode.destroyBlock(original), "Pack the Mine for relocation");
        var packed = level.getEntitiesOfClass(ItemEntity.class, new AABB(original).inflate(2),
                drop -> drop.getItem().is(ColoniesContent.MINE_ITEM.get()));
        test.assertValueEqual(packed.size(), 1, "Packing produces one Mine item");
        var relocated = MINE.north(3);
        place(test, player, relocated, packed.getFirst().getItem().copy());
        var placed = FacilityBlock.find(level, test.absolutePos(relocated), test.getBlockState(relocated));
        test.assertTrue(placed == mine && placed.level() == 3, "Relocation keeps the Mine's identity and level");
        test.assertValueEqual(placed.experience(), 0L, "Relocation keeps the max-level XP state intact");
        test.succeed();
    }

    static void completeLoads(GameTestHelper test, ColoniesData data, UUID worker,
                                      ColoniesData.Facility warehouse, int count) {
        for (int load = 0; load < count; load++) {
            test.assertTrue(data.produce(test.getLevel(), worker, new ItemStack(Items.RAW_GOLD)), "A new load is accepted");
            test.assertTrue(data.deposit(worker, warehouse), "The completed load moves into the Warehouse");
        }
    }

    private static void assertProgress(GameTestHelper test, WorkplaceMenu menu, long xp, int threshold, double fill, boolean ready) {
        menu.broadcastChanges();
        var progress = menu.view().progress();
        test.assertValueEqual(progress.experience(), xp, "The menu shows current Mine XP");
        test.assertValueEqual(progress.nextThreshold(), threshold, "The menu shows the next XP threshold");
        test.assertValueEqual(progress.progress(), fill, "The meter shows the current level's progress");
        test.assertValueEqual(progress.isReady(), ready, "The meter reports whether an upgrade is ready");
    }

    static void focusedDelivery(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkEmeralds");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var warehouse = FacilityBlock.find(level, test.absolutePos(WAREHOUSE), test.getBlockState(WAREHOUSE));
        var worker = recruit(test, player, STATUE);
        worker.snapTo(Vec3.atBottomCenterOf(MinerWork.entrance(mine)));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(MINE.north())));
        use(test, player, MINE, ItemStack.EMPTY);
        action(test, player, mine, "assign", worker.getUUID());
        var menu = (WorkplaceMenu) player.containerMenu;
        clickWith(menu, player, FIRST_MACHINE, new ItemStack(ColoniesContent.PRECISION_CORE_DRILL.get()));
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.EMERALD)),
                "An output without a suitable pickaxe cannot be selected");
        for (int practice = 0; practice < 3; practice++) {
            worker.gainExperience(level, ClockworkColonies.id("mine"));
        }
        test.assertValueEqual(mine.experience(), 0L, "Personal Mining XP never changes Mine XP");
        var data = ColoniesData.get(level);
        test.startSequence()
                .thenExecuteAfter(150, () -> {
                    test.assertTrue(warehouse.inventory().isEmpty() && data.cargo(worker.getUUID()).isEmpty(),
                            "A Mine without a pickaxe produces nothing");
                    test.assertValueEqual(mine.experience(), 0L, "Unsuccessful work earns no Mine XP");
                    assertMiningXp(test, player, worker, 3);
                    use(test, player, MINE, ItemStack.EMPTY);
                    var reopened = (WorkplaceMenu) player.containerMenu;
                    clickWith(reopened, player, 0, new ItemStack(Items.IRON_PICKAXE));
                    focus(test, player, Items.EMERALD);
                })
                .thenWaitUntil(() -> test.assertValueEqual(mine.goodsCount(), 2,
                        "The Mine accumulates two focused emerald loads"))
                .thenExecute(() -> {
                    test.assertTrue(warehouse.inventory().isEmpty(), "A batch below the threshold has not departed");
                    test.assertTrue(mine.goodsContents().stream().allMatch(stack -> stack.is(Items.EMERALD)),
                            "No non-focused loads were generated");
                    test.assertValueEqual(mine.inventory().getItem(0).getDamageValue(), 0, "Two focused cycles do not reach a wear check");
                    test.assertValueEqual(mine.experience(), 2L, "The Mine earns exactly one XP per completed load");
                    assertMiningXp(test, player, worker, 5);
                    use(test, player, MINE, ItemStack.EMPTY);
                    var goodsMenu = (WorkplaceMenu) player.containerMenu;
                    goodsMenu.broadcastChanges();
                    test.assertTrue(goodsMenu.takeGoods(player, goodsMenu.goods().revision(), 0), "Clear the test batch before seeding facility XP");
                    completeLoads(test, data, worker.getUUID(), warehouse, 248);
                })
                .thenWaitUntil(() -> test.assertTrue(mine.goodsContents().stream().anyMatch(stack -> stack.is(Items.EMERALD)),
                        "Normal mining continues at the XP cap"))
                .thenExecute(() -> {
                    test.assertValueEqual(mine.experience(), 250L, "Production after the cap does not add XP");
                    assertMiningXp(test, player, worker, 6);
                    action(test, player, mine, "release", null);
                })
                .thenExecuteAfter(110, () -> test.assertValueEqual(mine.experience(), 250L, "An unstaffed Mine earns no XP"))
                .thenSucceed();
    }

    static void crafting(GameTestHelper test) {
        SharedRecipeTests.check(test, "clockwork_colonies:animal_feed", 3, 4,
                Items.WHEAT, Items.WHEAT_SEEDS, Items.CARROT);
        SharedRecipeTests.check(test, "clockwork_colonies:farm", 3, 1,
                Items.BIRCH_FENCE, Items.IRON_HOE, Items.BIRCH_FENCE, Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK, Items.DIRT, Items.WHEAT_SEEDS, Items.DIRT);
        SharedRecipeTests.check(test, "clockwork_colonies:forge", 3, 1,
                Items.POLISHED_TUFF, Items.BLAST_FURNACE, Items.POLISHED_TUFF,
                Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK,
                Items.POLISHED_TUFF, Items.BLAZE_ROD, Items.POLISHED_TUFF);
        SharedRecipeTests.check(test, "clockwork_colonies:husbandry", 3, 1,
                Items.BIRCH_FENCE, Items.WHEAT, Items.BIRCH_FENCE, Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK, Items.BIRCH_LOG, Items.BIRCH_LOG, Items.BIRCH_LOG);
        SharedRecipeTests.check(test, "clockwork_colonies:lubricant", 2, 1,
                Items.HONEYCOMB, Items.MAGMA_CREAM);
        SharedRecipeTests.check(test, "clockwork_colonies:lumberyard", 3, 1,
                Items.BIRCH_FENCE, Items.IRON_AXE, Items.BIRCH_FENCE, Items.COPPER_BLOCK, CoreContent.GEAR_ASSEMBLY.get(), Items.COPPER_BLOCK, Items.BIRCH_LOG, Items.BIRCH_SAPLING, Items.BIRCH_LOG);
        SharedRecipeTests.check(test, "clockwork_colonies:mine", 3, 1,
                Items.COPPER_BLOCK, Items.COPPER_BLOCK, Items.COPPER_BLOCK, Items.COPPER_BLOCK, Items.IRON_PICKAXE, Items.COPPER_BLOCK, Items.POLISHED_TUFF, Items.POLISHED_TUFF, Items.POLISHED_TUFF);
        SharedRecipeTests.check(test, "clockwork_colonies:quarry", 3, 1,
                Items.BIRCH_FENCE, Items.COPPER_BLOCK, Items.BIRCH_FENCE, Items.COPPER_BLOCK, Items.IRON_PICKAXE, Items.COPPER_BLOCK, Items.COBBLESTONE, Items.COBBLESTONE, Items.COBBLESTONE);
        SharedRecipeTests.check(test, "clockwork_colonies:repair_station", 3, 1,
                Items.POLISHED_TUFF, CoreContent.GEAR_ASSEMBLY.get(), Items.POLISHED_TUFF,
                Items.COPPER_BLOCK, Items.SMITHING_TABLE, Items.COPPER_BLOCK,
                Items.POLISHED_TUFF, Items.GHAST_TEAR, Items.POLISHED_TUFF);
        SharedRecipeTests.check(test, "clockwork_colonies:warehouse", 3, 1,
                Items.CHEST, CoreContent.GEAR_ASSEMBLY.get(), Items.CHEST, Items.COPPER_BLOCK, Items.BIRCH_LOG, Items.COPPER_BLOCK, Items.POLISHED_TUFF, Items.BIRCH_LOG, Items.POLISHED_TUFF);
        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        var housing = ColoniesContent.REINFORCED_HOUSING.get();
        var shaft = ColoniesContent.DRIVE_SHAFT.get();
        var piston = ColoniesContent.MECHANICAL_PISTON.get();
        var air = Items.AIR;
        var copper = Items.COPPER_INGOT;
        var iron = Items.IRON_INGOT;
        var nugget = Items.IRON_NUGGET;
        craft(test, "gear_assembly", gear, 3, air, copper, air, copper, nugget, copper, air, copper, air);
        craft(test, "reinforced_housing", housing, 3, Items.COPPER_BLOCK, iron, Items.COPPER_BLOCK, iron, Items.POLISHED_TUFF, iron, Items.COPPER_BLOCK, iron, Items.COPPER_BLOCK);
        craft(test, "drive_shaft", shaft, 1, iron, copper, iron);
        craft(test, "mechanical_piston", piston, 3, air, iron, air, gear, Items.PISTON, Items.REDSTONE);
        craft(test, "rotary_borer", ColoniesContent.ROTARY_BORER.get(), 3, air, iron, air, housing, shaft, iron, air, gear, air);
        craft(test, "percussion_drill", ColoniesContent.PERCUSSION_DRILL.get(), 3, air, Items.ANVIL, air, housing, piston, Items.BLAZE_ROD, air, gear, air);
        craft(test, "precision_core_drill", ColoniesContent.PRECISION_CORE_DRILL.get(), 3,
                air, Items.DIAMOND, air, housing, shaft, Items.DIAMOND, air, gear, air);
        craft(test, "workplace_upgrade_kit_2", ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get(), 3,
                Items.COPPER_BLOCK, gear, Items.COPPER_BLOCK, air, housing, air, Items.COPPER_BLOCK, gear, Items.COPPER_BLOCK);
        craft(test, "workplace_upgrade_kit_3", ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get(), 3,
                Items.IRON_BLOCK, gear, Items.IRON_BLOCK, shaft, housing, shaft, Items.IRON_BLOCK, gear, Items.IRON_BLOCK);
        test.succeed();
    }

    private static void craft(GameTestHelper test, String id, Item output, int width, Item... pattern) {
        var key = ResourceKey.create(Registries.RECIPE, ClockworkColonies.id(id));
        var recipe = (ShapedRecipe) test.getLevel().getServer().getRecipeManager().byKey(key).orElseThrow().value();
        var input = CraftingInput.of(width, pattern.length / width, java.util.Arrays.stream(pattern).map(ItemStack::new).toList());
        test.assertTrue(recipe.matches(input, test.getLevel()), "The authored crafting grid matches " + id);
        test.assertTrue(recipe.assemble(input).is(output), "Crafting returns " + id);
    }

    private static void roundTripMenu(GameTestHelper test, WorkplaceMenu server, MenuPlayer player) {
        var registries = test.getLevel().registryAccess();
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            WorkplaceView.Update.STREAM_CODEC.encode(buffer, new WorkplaceView.Update(server.containerId, server.view()));
            var packet = WorkplaceView.Update.STREAM_CODEC.decode(buffer);
            buffer.clear();
            buffer.writeEnum(FacilityKind.MINE);
            var client = ColoniesContent.WORKPLACE_MENU.get().create(packet.menuId(), player.getInventory(), buffer);
            client.accept(packet.view());
            test.assertValueEqual(client.view().progress(), server.view().progress(), "The same level, XP and meter state reach the client");
            test.assertValueEqual(client.view().outputs(), server.view().outputs(), "The same output pool reaches the client");
            test.assertValueEqual(client.view().focuses(), server.view().focuses(), "The same production focus reaches the client");
            test.assertTrue(client.getSlot(FIRST_MACHINE + 2).isActive(), "The synced level enables the visible third slot");
        } finally {
            buffer.release();
        }
    }

    private static void clickWith(WorkplaceMenu menu, MenuPlayer player, int index, ItemStack carried) {
        menu.setCarried(carried);
        menu.clicked(index, 0, ContainerInput.PICKUP, player);
    }

    static boolean useKit(GameTestHelper test, ServerPlayer player, BlockPos relative, ItemStack kit) {
        var pos = test.absolutePos(relative);
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        return player.gameMode.useItemOn(player, test.getLevel(), kit, InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false)).consumesAction();
    }

    private static void expectOutputs(GameTestHelper test, WorkplaceMenu menu, Item... extras) {
        var expected = new ArrayList<>(List.of(Items.COAL, Items.RAW_COPPER));
        expected.addAll(List.of(extras));
        test.assertValueEqual(menu.view().outputs().stream().map(WorkplaceView.Output::item).toList(),
                expected, "The pool is the unique union of starter and installed equipment material groups");
    }
}
