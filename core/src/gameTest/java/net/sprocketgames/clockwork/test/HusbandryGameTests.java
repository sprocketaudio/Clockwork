package net.sprocketgames.clockwork.test;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.FacilityMarker;
import net.sprocketgames.clockwork.colonies.HusbandryWork;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalMarker;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;

import static net.sprocketgames.clockwork.test.MineGameTests.completeLoads;
import static net.sprocketgames.clockwork.test.MineGameTests.useKit;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class HusbandryGameTests {
    private static final BlockPos SHRINKER = new BlockPos(4, 1, 6);
    private static final BlockPos PEN = new BlockPos(7, 1, 4);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private HusbandryGameTests() {}

    static void captureAndDecorate(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkCage");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        test.setBlock(SHRINKER, CoreContent.SHRINKING_MACHINE.get());
        var animal = EntityType.SHEEP.create(level, EntitySpawnReason.TRIGGERED);
        animal.setColor(DyeColor.BLUE);
        animal.setCustomName(Component.literal("Bluebell"));
        animal.snapTo(Vec3.atBottomCenterOf(test.absolutePos(STATUE)));
        test.assertTrue(level.addFreshEntity(animal), "Spawn a blue sheep");
        var empty = new ItemStack(CoreContent.CAGE.get());
        player.setItemInHand(HAND, empty);
        test.assertTrue(player.interactOn(animal, HAND, Vec3.ZERO).consumesAction(), "Cage captures a sheep through normal interaction");
        test.assertTrue(animal.isRemoved(), "The captured original is removed");
        var occupied = player.getItemInHand(HAND);
        var savedAnimal = AnimalData.read(occupied);
        test.assertTrue(savedAnimal != null, "The cage contains the animal");
        test.assertValueEqual(savedAnimal.woolColor(), DyeColor.BLUE, "The Cage preserves color");
        test.assertValueEqual(savedAnimal.name(), Optional.of(Component.literal("Bluebell")), "The Cage preserves a custom name");
        var second = new MenuPlayer(level, "ClockworkSecondCage");
        second.setItemInHand(HAND, new ItemStack(CoreContent.CAGE.get()));
        test.assertFalse(CoreContent.CAGE.get().interactLivingEntity(second.getItemInHand(HAND), second, animal, HAND).consumesAction(),
                "A second player cannot capture the removed animal");
        use(test, player, SHRINKER, occupied);
        test.runAfterDelay(60, () -> {
            test.assertTrue(player.getItemInHand(HAND).isEmpty(), "Shrinking consumes the occupied cage");
            var outputs = level.getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(SHRINKER)).inflate(2));
            test.assertValueEqual(outputs.size(), 1, "The press ejects one output without returning the cage");
            var drop = outputs.getFirst();
            var miniature = drop.getItem().copy();
            test.assertTrue(miniature.is(CoreContent.MINIATURE_ANIMAL_ITEM.get()), "The output is the miniature animal");
            drop.discard();
            test.assertValueEqual(AnimalData.read(miniature), savedAnimal, "Shrinking preserves the animal");
            place(test, player, STATUE, miniature);
            var pos = test.absolutePos(STATUE);
            var marker = (MiniatureAnimalMarker) level.getBlockEntity(pos);
            test.assertValueEqual(marker.animal(), savedAnimal, "Players can place a decorative animal without a colony");
            var loaded = new MiniatureAnimalMarker(pos, marker.getBlockState());
            loaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(),
                    marker.saveWithoutMetadata(level.registryAccess())));
            test.assertValueEqual(loaded.animal(), savedAnimal, "A decorative animal survives saving");
            test.assertTrue(player.gameMode.destroyBlock(pos), "Pick up the decorative animal by mining");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1),
                    item -> item.getItem().is(CoreContent.MINIATURE_ANIMAL_ITEM.get()));
            test.assertValueEqual(drops.size(), 1, "Breaking returns exactly one animal");
            test.assertValueEqual(AnimalData.read(drops.getFirst().getItem()), savedAnimal, "Retrieval preserves the sheep");
            var collected = drops.getFirst().getItem().copy();
            drops.getFirst().discard();
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            place(test, player, STATUE, collected);
            test.assertTrue(player.getItemInHand(HAND).isEmpty(), "Creative placement cannot copy the captured animal");

            var rabbit = EntityType.RABBIT.create(level, EntitySpawnReason.TRIGGERED);
            var variant = new CompoundTag();
            variant.putInt("RabbitType", Rabbit.Variant.BLACK.id());
            rabbit.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), variant));
            test.assertValueEqual(AnimalData.capture(rabbit).properties().getIntOr("RabbitType", -1), Rabbit.Variant.BLACK.id(),
                    "Rabbit variants survive capture");
            test.succeed();
        });
    }

    static void configuredAnimal(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test, "PackAnimal");
        place(test, player, PEN, new ItemStack(ColoniesContent.HUSBANDRY_ITEM.get()));
        var goat = EntityType.GOAT.create(level, EntitySpawnReason.TRIGGERED);
        goat.snapTo(Vec3.atBottomCenterOf(test.absolutePos(STATUE)));
        test.assertTrue(level.addFreshEntity(goat), "Spawn an animal added to the Cage tag by a data pack");
        player.setItemInHand(HAND, new ItemStack(CoreContent.CAGE.get()));
        test.assertTrue(player.interactOn(goat, HAND, Vec3.ZERO).consumesAction(), "The cage captures the configured species");
        var stored = AnimalData.read(player.getItemInHand(HAND));
        test.assertValueEqual(stored.species().toString(), "minecraft:goat", "The occupied cage stores the real species");

        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(PEN)).add(0, 0, -2));
        use(test, player, PEN, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        var miniature = miniature(stored);
        test.assertTrue(menu.getSlot(HusbandryWork.FIRST_ANIMAL).mayPlace(miniature), "The pen accepts the configured species");
        put(menu, player, HusbandryWork.FIRST_ANIMAL, miniature);
        var pen = facility(test, PEN);
        test.assertValueEqual(pen.outputs(level).stream().map(WorkplaceView.Output::item).toList(),
                List.of(Items.STRING), "The pen lists the pack-defined animal output");
        test.succeed();
    }

    static void tiersAndFocus(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test, "ClockworkPenTiers");
        checkCapturedPens(test);
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        place(test, player, PEN, new ItemStack(ColoniesContent.HUSBANDRY_ITEM.get()));
        var pen = facility(test, PEN);
        var worker = recruit(test, player, STATUE);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(PEN)).add(0, 0, -2));
        action(test, player, pen, PEN, "assign", worker.getUUID());
        var menu = (WorkplaceMenu) player.containerMenu;
        var second = menu.getSlot(HusbandryWork.SECOND_ANIMAL);
        var sheep = EntityType.SHEEP.create(level, EntitySpawnReason.TRIGGERED);
        sheep.setColor(DyeColor.RED);
        var redSheep = miniature(AnimalData.capture(sheep));
        var chicken = miniature(AnimalData.capture(EntityType.CHICKEN.create(level, EntitySpawnReason.TRIGGERED)));
        var first = menu.getSlot(HusbandryWork.FIRST_ANIMAL);
        test.assertFalse(second.isActive(), "The second animal slot is locked at Level 1");
        test.assertTrue(first.mayPlace(redSheep), "An supported animal is accepted");
        put(menu, player, HusbandryWork.FIRST_ANIMAL, redSheep);
        test.assertValueEqual(pen.outputs(level).stream().map(WorkplaceView.Output::item).toList(),
                List.of(Items.RED_WOOL, Items.MUTTON), "Sheep color determines wool output");
        focus(test, player, Items.MUTTON);
        test.assertFalse(menu.selectFocus(player, menu.view().revision(), Optional.of(Items.EGG)), "An unsupported output cannot be focused");

        var data = ColoniesData.get(level);
        var warehouse = facility(test, WAREHOUSE);
        completeLoads(test, data, worker.getUUID(), warehouse, 250);
        test.assertTrue(useKit(test, player, PEN, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get())), "Install Level 2 kit");
        test.assertBlockProperty(PEN, FacilityBlock.APPEARANCE, 2);
        test.assertFalse(second.isActive(), "The second animal slot stays locked at Level 2");
        focus(test, player, Items.RED_WOOL);
        test.assertValueEqual(pen.focuses().size(), 2, "Level 2 provides two focus choices");
        completeLoads(test, data, worker.getUUID(), warehouse, 750);
        test.assertTrue(useKit(test, player, PEN, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get())), "Install Level 3 kit");
        test.assertBlockProperty(PEN, FacilityBlock.APPEARANCE, 3);
        test.assertTrue(second.isActive(), "The second animal unlocks at Level 3");
        put(menu, player, HusbandryWork.SECOND_ANIMAL, redSheep.copy());
        test.assertValueEqual(pen.outputs(level).size(), 2, "Identical species do not duplicate the output pool");
        menu.clicked(HusbandryWork.SECOND_ANIMAL, 0, ContainerInput.PICKUP, player);
        test.assertValueEqual(AnimalData.read(menu.getCarried()), AnimalData.read(redSheep), "Removing a housed animal returns its data");
        put(menu, player, HusbandryWork.SECOND_ANIMAL, chicken);
        test.assertValueEqual(pen.outputs(level).size(), 5, "A second species broadens the output pool");
        focus(test, player, Items.EGG);
        test.assertValueEqual(pen.focuses().size(), 3, "Level 3 provides three focus choices");
        menu.clicked(HusbandryWork.SECOND_ANIMAL, 0, ContainerInput.PICKUP, player);
        test.assertFalse(pen.focuses().contains(Items.EGG), "Removing an animal clears unavailable focus");

        var packed = pen.id();
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(PEN)), "The pen can be packed");
        test.assertTrue(data.facility(packed).plot() == null, "The packed site is detached");
        test.assertValueEqual(AnimalData.read(data.facility(packed).inventory().getItem(0)), AnimalData.read(redSheep),
                "Packing preserves the housed animal");
        test.succeed();
    }

    private static void checkCapturedPens(GameTestHelper test) {
        var kind = FacilityKind.HUSBANDRY;
        for (int level = 1; level <= 3; level++) {
            test.assertValueEqual(kind.appearanceForLevel(level), level, "Each pen has an authored model");
            var blocks = kind.structure(level).blocks();
            test.assertValueEqual(blocks.values().stream().filter(state -> state.is(Blocks.HAY_BLOCK)).count(),
                    13L, "The hay piles are present");
            for (var entry : blocks.entrySet()) {
                if (!entry.getValue().is(Blocks.OAK_FENCE)) continue;
                for (var side : Direction.Plane.HORIZONTAL) {
                    var neighbor = blocks.get(entry.getKey().relative(side));
                    if (neighbor != null && neighbor.is(Blocks.HAY_BLOCK)) {
                        test.assertFalse(entry.getValue().getValue(FenceBlock.PROPERTY_BY_DIRECTION.get(side)),
                                "The fence does not connect to the hay");
                    }
                }
            }
            for (int x = 7; x <= 8; x++) {
                test.assertFalse(blocks.containsKey(new BlockPos(x, 1, 0)), "The centre entrance stays open");
            }
        }
    }

    static void productionAndDelivery(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test, "ClockworkPenWork");
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        place(test, player, PEN, new ItemStack(ColoniesContent.HUSBANDRY_ITEM.get()));
        var pen = facility(test, PEN);
        var warehouse = facility(test, WAREHOUSE);
        var worker = recruit(test, player, STATUE, MechanicalTrait.SMOOTH_GEARS);
        var data = ColoniesData.get(level);
        var skill = ClockworkColonies.id("husbandry");
        var chicken = miniature(AnimalData.capture(EntityType.CHICKEN.create(level, EntitySpawnReason.TRIGGERED)));
        pen.inventory().setItem(HusbandryWork.FIRST_ANIMAL, chicken);
        pen.inventory().setItem(HusbandryWork.FEED, new ItemStack(ColoniesContent.ANIMAL_FEED.get(), 2));
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(PEN)).add(0, 0, -2));
        var marker = (FacilityMarker) level.getBlockEntity(test.absolutePos(PEN));
        var firstUnboosted = new long[1];
        var remainingOnDeparture = new int[1];
        test.startSequence().thenExecuteAfter(110, () -> {
            test.assertValueEqual(pen.experience(), 0L, "An unstaffed pen does not produce");
            test.assertFalse(marker.active(), "An unstaffed pen stays dark");
            test.assertValueEqual(pen.inventory().getItem(HusbandryWork.FEED).getCount(), 2, "Idle pens do not consume feed");
            action(test, player, pen, PEN, "assign", worker.getUUID());
            completeLoads(test, data, worker.getUUID(), warehouse, 250);
            test.assertTrue(useKit(test, player, PEN, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get())),
                    "A Level 2 pen can rotate between two outputs");
            focus(test, player, Items.EGG);
            focus(test, player, Items.FEATHER);
            worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(pen)));
        }).thenWaitUntil(() -> test.assertTrue(marker.active(), "A working keeper lights the pen"))
                .thenWaitUntil(() -> test.assertTrue(pen.boostRemaining() > 0, "Active work starts a feed charge"))
                .thenExecute(() -> {
                    var menu = (WorkplaceMenu) player.containerMenu;
                    menu.broadcastChanges();
                    test.assertValueEqual(menu.boostSecondsPerItem(), 30, "Each feed grants 30 seconds in the UI");
                    test.assertValueEqual(menu.remainingBoostSeconds(), 30, "The active reserve is exposed to the tooltip");
                    test.assertValueEqual(pen.boostRemaining(), 599, "The first productive tick charges and spends one tick");
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, skill), 1, "The first productive cycle earns XP"))
                .thenExecute(() -> {
                    test.assertValueEqual(pen.experience(), 1L, "Facility XP is separate");
                    test.assertValueEqual(pen.boostRemaining(), 533, "The first round takes 67 active ticks at 150% speed");
                    test.assertValueEqual(pen.inventory().getItem(HusbandryWork.FEED).getCount(), 1, "Only one feed paid for the charge");
                    test.assertValueEqual(AnimalData.read(pen.inventory().getItem(0)), AnimalData.read(chicken), "Production keeps the animal");
                    pen.inventory().setItem(HusbandryWork.FEED, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, skill), 9, "Production continues after removing the feed stack"))
                .thenExecute(() -> {
                    test.assertValueEqual(pen.boostRemaining(), 0, "The charge expires mid-round before round nine completes");
                    firstUnboosted[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, skill), 10, "An exhausted reserve allows normal work"))
                .thenExecute(() -> {
                    test.assertValueEqual(level.getGameTime() - firstUnboosted[0], 100L, "An unfed production round takes 100 ticks");
                    pen.inventory().setItem(HusbandryWork.FEED, new ItemStack(ColoniesContent.ANIMAL_FEED.get()));
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, skill), 12, "The keeper completes a delivery batch"))
                .thenExecute(() -> {
                    remainingOnDeparture[0] = pen.boostRemaining();
                    test.assertTrue(remainingOnDeparture[0] > 0, "The second charge still has time left when the keeper leaves");
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(warehouse.inventory().countItem(Items.EGG), 6, "The keeper delivers six eggs");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.FEATHER), 6, "The same batch contains six feathers");
                })
                .thenExecute(() -> {
                    test.assertValueEqual(pen.boostRemaining(), remainingOnDeparture[0], "Delivery does not spend active feed time");
                    test.assertTrue(worker.professionExperience(level, skill) >= 12, "Unfed work continues to grant personal XP");
                    for (int xp = worker.professionExperience(level, skill); xp < 1500; xp++) {
                        worker.gainExperience(level, skill);
                    }
                    test.assertTrue(worker.hasMastery(level, skill), "Level 5 unlocks Gentle Handler");
                    test.assertValueEqual(worker.workBonus(level, skill, GolemBonus.FEED_SAVING), 25, "Gentle Handler saves feed");
                    test.assertValueEqual(worker.workYield(level, skill), 2, "Master Husbandry retains the shared yield bonus");
                    test.assertValueEqual(worker.professionExperience(level, ClockworkColonies.id("farm")), 0, "Husbandry XP stays separate");
                }).thenSucceed();
    }

    static void frozenPose(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test, "ClockworkPose");
        var name = Component.literal("Tuppence");
        var statue = ShrinkingMachineTests.portable(test, name);
        var identity = statue.get(DataComponents.CUSTOM_DATA).copyTag().read("golem", UUIDUtil.CODEC).orElseThrow();
        place(test, player, STATUE, statue);
        use(test, player, STATUE, ItemStack.EMPTY);
        test.assertTrue(player.containerMenu instanceof net.sprocketgames.clockwork.core.menu.DetailsMenu, "Inspect frozen golem");
        player.closeContainer();
        player.setShiftKeyDown(true);
        use(test, player, STATUE, ItemStack.EMPTY);
        player.setShiftKeyDown(false);
        var pos = test.absolutePos(STATUE);
        var marker = (MiniatureStatueData) level.getBlockEntity(pos);
        test.assertValueEqual(marker.name(), name, "A placed frozen statue retains its name");
        var pose = marker.getBlockState().getValue(CopperGolemStatueBlock.POSE);
        test.assertValueEqual(pose, CopperGolemStatueBlock.Pose.STANDING.getNextPose(), "Sneak-click cycles through vanilla poses");
        test.assertTrue(player.containerMenu == player.inventoryMenu, "Cycling a statue pose opens no profile");
        test.assertTrue(player.gameMode.destroyBlock(pos), "Pick up the golem statue");
        var stack = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1),
                item -> item.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get())).getFirst().getItem();
        place(test, player, STATUE, stack);
        test.assertValueEqual(level.getBlockState(pos).getValue(CopperGolemStatueBlock.POSE), pose,
                "The chosen pose survives pickup and placement");
        use(test, player, STATUE, new ItemStack(Items.IRON_AXE));
        var worker = level.getEntity(identity);
        test.assertTrue(worker != null, "The original identity can be revived after moving a posed statue");
        test.assertValueEqual(worker.getCustomName(), name, "Revival preserves the name");
        test.succeed();
    }

    private static void put(WorkplaceMenu menu, MenuPlayer player, int slot, ItemStack item) {
        menu.setCarried(item.copy());
        menu.clicked(slot, 0, ContainerInput.PICKUP, player);
    }

    private static ItemStack miniature(AnimalData data) {
        return data.store(new ItemStack(CoreContent.MINIATURE_ANIMAL_ITEM.get()));
    }

    private static MenuPlayer owner(GameTestHelper test, String name) {
        var player = new MenuPlayer(test.getLevel(), name);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        return player;
    }

    private static ColoniesData.Facility facility(GameTestHelper test, BlockPos relative) {
        var pos = test.absolutePos(relative);
        return FacilityBlock.find(test.getLevel(), pos, test.getLevel().getBlockState(pos));
    }
}
