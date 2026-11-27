package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.GolemRecords.Membership;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueBlock;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueItem;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

final class RecruitmentGameTests {
    private static final BlockPos HALL = new BlockPos(0, 1, 0);
    private static final BlockPos STATUE = new BlockPos(5, 1, 2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private RecruitmentGameTests() {
    }

    static void townHallFootprint(GameTestHelper test) {
        var founder = player(test);
        prepareFloor(test);
        var cornerTile = new BlockPos(1, 1, 1);
        var formerTile = new BlockPos(3, 1, 3);
        test.setBlock(cornerTile, Blocks.STONE);
        test.setBlock(formerTile, Blocks.STONE);
        founder.setItemInHand(HAND, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        test.assertFalse(click(test, founder, HALL.below(), Direction.UP).consumesAction(), "An obstruction should block placement");
        test.assertValueEqual(founder.getItemInHand(HAND).getCount(), 1, "Hall item after denied placement");
        test.assertBlockPresent(Blocks.AIR, HALL);

        test.setBlock(cornerTile, Blocks.AIR);
        found(test, founder);
        var absoluteHall = test.absolutePos(HALL);
        var legacyCorner = CoreContent.TOWN_HALL.get().defaultBlockState();
        test.assertTrue(legacyCorner.getShape(test.getLevel(), absoluteHall).isEmpty(), "Empty legacy tiles cannot be targeted");
        test.assertTrue(legacyCorner.getCollisionShape(test.getLevel(), absoluteHall).isEmpty(), "Empty legacy tiles admit movement");
        int solidTiles = 0;
        test.assertValueEqual(TownHallPlot.footprint(true), 2, "Compact Town Hall width");
        for (BlockPos tile : TownHallPlot.tiles(HALL, true)) {
            test.assertBlockPresent(CoreContent.TOWN_HALL.get(), tile);
            var absolute = test.absolutePos(tile);
            test.assertValueEqual(TownHallBlock.origin(absolute, test.getBlockState(tile)), absoluteHall, "Tile origin");
            test.assertBlockProperty(tile, TownHallBlock.COMPACT, true);
            if (!test.getBlockState(tile).getCollisionShape(test.getLevel(), absolute).isEmpty()) {
                solidTiles++;
            }
        }
        test.assertTrue(solidTiles > 0, "The miniature bell structure has collision");
        test.assertBlockPresent(Blocks.STONE, formerTile);
        test.assertValueEqual(TownHallPlot.APPEARANCE.insetX(), 0.4375, "Centered pavilion inset");
        var mineSource = test.getLevel().getStructureManager()
                .get(Identifier.fromNamespaceAndPath("clockwork_colonies", "mine/level_1")).orElseThrow();
        test.assertValueEqual(mineSource.getSize(), new Vec3i(5, 5, 8), "Mine source dimensions");
        var mine = new CenteredMiniature(mineSource.getSize().getX(), mineSource.getSize().getZ());
        for (Rotation rotation : Rotation.values()) {
            test.assertValueEqual(TownHallPlot.APPEARANCE.position(4.5, 1, 4.5, rotation),
                    new Vec3(1, 1.0 / 256, 1), "The centered Town Hall ground meets the terrain");
            test.assertValueEqual(mine.position(2.5, 1, 4, rotation),
                    new Vec3(0.5, 1.0 / 256, 0.5), "The centered Mine floor meets the terrain");
        }
        var data = TownHallData.get(test.getLevel());
        var settlement = data.forOwner(founder.getUUID());
        test.assertTrue(settlement.contains(absoluteHall.offset(-15, 100, -15)), "Northwest territory edge");
        test.assertTrue(settlement.contains(absoluteHall.offset(16, -100, 16)), "Southeast territory edge");
        test.assertFalse(settlement.contains(absoluteHall.offset(17, 0, 16)), "Position east of territory");
        var legacy = new TownHallData.Settlement(settlement.id(), settlement.owner(), settlement.location(), 1, false);
        test.assertTrue(legacy.contains(absoluteHall.offset(17, 0, 17)), "A legacy hall keeps its original territory edge");
        test.assertFalse(legacy.contains(absoluteHall.offset(-15, 0, -15)), "A legacy hall keeps its original territory origin");
        test.assertFalse(data.canFound(test.getLevel(), absoluteHall.east(63), UUID.randomUUID()), "Territory reservations must not overlap");
        test.assertTrue(data.canFound(test.getLevel(), absoluteHall.east(64), UUID.randomUUID()), "Territory reservations can share an edge");

        var other = player(test);
        var corner = test.absolutePos(cornerTile);
        test.assertFalse(other.gameMode.destroyBlock(corner), "Another player cannot dismantle the Hall");
        test.assertTrue(founder.gameMode.destroyBlock(corner), "The owner can dismantle the Hall");
        test.assertTrue(data.forOwner(founder.getUUID()) == null, "Dismantling releases the occupied location");
        for (BlockPos tile : TownHallPlot.tiles(HALL, true)) {
            test.assertBlockPresent(Blocks.AIR, tile);
        }
        test.assertBlockPresent(Blocks.STONE, formerTile);
        test.succeed();
    }

    static void discoveryRecruit(GameTestHelper test) {
        prepareFloor(test);
        var player = player(test);
        found(test, player);
        var level = test.getLevel();
        var id = UUID.randomUUID();
        var token = UUID.randomUUID();
        var trait = net.sprocketgames.clockwork.core.golem.MechanicalTrait.REINFORCED_CHASSIS;
        var rewards = new net.sprocketgames.clockwork.colonies.DiscoveryRewards(java.util.List.of(0, 0, 0, 0, 1), 1);
        var random = net.minecraft.util.RandomSource.create(281);
        var skills = rewards.roll(random, java.util.Optional.empty(), java.util.Optional.empty());
        var masters = skills.entrySet().stream().filter(skill -> skill.getValue() == 1500)
                .map(java.util.Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
        test.assertTrue(skills.size() == 2 && masters.size() == 1, "Generate a Master with a second trained profession");
        var novice = GolemRecords.get(level).createPortable();
        test.assertTrue(novice.experience().isEmpty() && novice.mastered().isEmpty(), "Ordinary new golems start untrained");
        var name = Component.literal("Copperleaf");
        test.setBlock(STATUE, CoreContent.MINIATURE_STATUE.get());
        var pos = test.absolutePos(STATUE);
        var data = (net.sprocketgames.clockwork.core.golem.MiniatureStatueData)level.getBlockEntity(pos);
        data.seedDiscovery(id, token, name, trait, skills);
        var saved = data.saveWithFullMetadata(level.registryAccess());
        level.removeBlockEntity(pos);
        level.setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess()));
        test.assertTrue(player.gameMode.destroyBlock(pos), "Collect discovered statue after save and reload");
        var drop = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), item -> item.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get())).getFirst();
        var portableToken = drop.getItem().get(DataComponents.CUSTOM_DATA).copyTag().read("token", UUIDUtil.CODEC).orElseThrow();
        var golem = revive(test, player, drop.getItem().copy(), STATUE);
        drop.discard();
        test.assertValueEqual(golem.getUUID(), id, "Generated golem ID survives revival");
        test.assertValueEqual(golem.getCustomName(), name, "Generated golem name survives revival");
        golem.freezeIntoMiniature(level);
        var again = scrape(test, player, STATUE);
        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), level.registryAccess())) {
            var record = GolemRecords.get(disk).find(again.getUUID(), portableToken, GolemRecords.Form.LIVING);
            test.assertTrue(record != null && record.startingTrait() == trait, "Starting trait survives");
            test.assertValueEqual(record.experience(), skills, "Both independent skills survive");
            test.assertValueEqual(record.mastered(), masters, "The primary permanent master trait survives");
        }
        // Old, uncollected discoveries keep the XP stored on their original statue.
        data.getPersistentData().remove("discovery_experience");
        data.getPersistentData().putString("discovery_skill", "clockwork_colonies:mine");
        data.getPersistentData().putInt("discovery_xp", 17);
        test.assertValueEqual(data.discoveryExperience(), java.util.Map.of(net.sprocketgames.clockwork.colonies.ClockworkColonies.id("mine"), 17), "Legacy discovery reward");
        test.succeed();
    }

    static void golemRecruitment(GameTestHelper test) {
        var player = player(test);
        prepareFloor(test);
        found(test, player);

        Component name = Component.literal("Rivet");
        ItemStack portable = ShrinkingMachineTests.portable(test, name);
        ItemStack copy = portable.copy();
        MiniatureGolem golem = revive(test, player, portable, STATUE);
        UUID identity = golem.getUUID();
        test.assertValueEqual(golem.getCustomName(), name, "Name through shrinking and revival");
        test.assertValueEqual(golem.membership(), Membership.ADMITTED, "Golem admitted within the owner's territory");
        assertWorkerSize(test, golem);
        assertLegacySizeMigration(test, 0.5);
        assertLegacySizeMigration(test, 1.0 / 3.0);
        assertLegacySizeMigration(test, 1.0 / 6.0);

        player.setItemInHand(HAND, copy);
        test.assertFalse(click(test, player, STATUE.below(), Direction.UP).consumesAction(), "Copied portable token cannot place a duplicate");
        player.snapTo(golem.position().add(0, 0, -1));
        var renamed = Component.literal("Rivet Brass");
        test.assertTrue(golem.rename(player, renamed.getString()), "The owning player can rename a revived golem");
        golem.setWeatherState(WeatherState.OXIDIZED);
        golem.setMaintenance(test.getLevel(), 37, 61);
        var startingTrait = golem.mechanicalTrait(test.getLevel());
        var mining = net.sprocketgames.clockwork.colonies.ClockworkColonies.id("mine");
        var farming = net.sprocketgames.clockwork.colonies.ClockworkColonies.id("farm");
        for (int cycle = 0; cycle < 1500; cycle++) {
            golem.gainExperience(test.getLevel(), mining);
            golem.gainExperience(test.getLevel(), farming);
        }
        int wearPeriod = startingTrait == net.sprocketgames.clockwork.core.golem.MechanicalTrait.HARDY_CONSTRUCTION ? 1500 : 1200;
        golem.recordActiveWork(test.getLevel(), wearPeriod - 1);
        golem.freezeIntoMiniature(test.getLevel());
        test.assertBlockPresent(CoreContent.MINIATURE_STATUE.get(), STATUE);
        var shape = test.getBlockState(STATUE).getShape(test.getLevel(), test.absolutePos(STATUE));
        test.assertTrue(Math.abs(shape.bounds().maxY - 14.0 / 64.0) < 1e-6, "The statue has a quarter-scale hitbox");
        test.assertTrue(golem.isRemoved(), "A frozen golem leaves no living copy");
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(STATUE)), "Frozen statue can be mined");
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(test.absolutePos(STATUE)).inflate(1.0),
                drop -> drop.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get()));
        test.assertValueEqual(drops.size(), 1, "One portable statue recovered");
        var recovered = drops.getFirst().getItem().copy();
        UUID token = recovered.get(DataComponents.CUSTOM_DATA).copyTag().read("token", UUIDUtil.CODEC).orElseThrow();
        drops.getFirst().discard();
        player.setItemInHand(HAND, recovered);
        test.assertTrue(click(test, player, STATUE.below(), Direction.UP).consumesAction(), "Recovered statue placement failed");
        player.setItemInHand(HAND, new ItemStack(Items.HONEYCOMB));
        test.assertTrue(click(test, player, STATUE, Direction.UP).consumesAction(), "A placed miniature can be waxed");
        player.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
        test.assertTrue(click(test, player, STATUE, Direction.UP).consumesAction(), "The axe should remove wax first");
        test.assertBlockPresent(CoreContent.MINIATURE_STATUE.get(), STATUE);
        var revived = scrape(test, player, STATUE);
        test.assertValueEqual(revived.getUUID(), identity, "Stable identity across freezing, mining and revival");
        test.assertValueEqual(revived.mechanicalTrait(test.getLevel()), startingTrait, "The starting trait survives a statue cycle");
        test.assertTrue(revived.hasMastery(test.getLevel(), mining) && revived.hasMastery(test.getLevel(), farming),
                "Both Master traits survive a full statue cycle");
        test.assertValueEqual(revived.getCustomName(), renamed, "The edited name survives a full statue cycle");
        var entitySave = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        revived.saveWithoutId(entitySave);
        var reloaded = CoreContent.MINIATURE_GOLEM.get().create(test.getLevel(), EntitySpawnReason.TRIGGERED);
        reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(), entitySave.buildResult()));
        assertWorkerSize(test, reloaded);
        test.assertValueEqual(reloaded.getCustomName(), renamed, "The edited name survives an entity save and reload");
        test.assertValueEqual(revived.condition(test.getLevel()), 37, "Condition survives freezing and revival");
        test.assertValueEqual(revived.lubrication(test.getLevel()), 61, "Lubrication survives freezing and revival");
        revived.recordActiveWork(test.getLevel(), 1);
        test.assertValueEqual(revived.condition(test.getLevel()), 36, "Partial work time survives revival");
        var server = test.getLevel().getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                DataFixers.getDataFixer(), test.getLevel().registryAccess())) {
            var restoredHall = TownHallData.get(disk).forOwner(player.getUUID());
            test.assertTrue(restoredHall != null, "Town Hall can be reloaded from disk");
            var restoredGolem = GolemRecords.get(disk).find(identity, token, GolemRecords.Form.LIVING);
            test.assertTrue(restoredGolem != null, "Golem identity can be reloaded from disk");
            test.assertValueEqual(restoredGolem.membership(), Membership.ADMITTED, "Saved golem membership");
            test.assertValueEqual(restoredGolem.startingTrait(), startingTrait, "The starting trait survives a disk reload");
            test.assertTrue(restoredGolem.mastered().containsAll(java.util.Set.of(mining, farming)),
                    "Both Master traits survive a disk reload");
            test.assertValueEqual(restoredGolem.settlement().orElseThrow(), restoredHall.id(), "Saved settlement identity");
            test.assertValueEqual(restoredGolem.maintenance().condition(), 36, "Condition survives a disk reload");
            test.assertValueEqual(restoredGolem.maintenance().lubrication(), 61, "Lubrication survives a disk reload");
        }
        test.succeed();
    }

    private static void assertLegacySizeMigration(GameTestHelper test, double previousScale) {
        var level = test.getLevel();
        var previous = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
        previous.getAttribute(Attributes.SCALE).setBaseValue(previousScale);
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        previous.saveWithoutId(saved);

        var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
        restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
        assertWorkerSize(test, restored);
    }

    private static void assertWorkerSize(GameTestHelper test, MiniatureGolem golem) {
        var vanilla = EntityType.COPPER_GOLEM.getDimensions();
        test.assertTrue(Math.abs(golem.getBbHeight() - vanilla.height() / 4) < 1e-6, "Worker hitbox height is quarter scale");
        test.assertTrue(Math.abs(golem.getBbWidth() - vanilla.width() / 4) < 1e-6, "Worker hitbox width is quarter scale");
        test.assertTrue(Math.abs(golem.getEyeHeight() - vanilla.eyeHeight() / 4) < 1e-6, "Worker eye height is quarter scale");
        var speed = golem.getAttribute(Attributes.MOVEMENT_SPEED);
        test.assertTrue(Math.abs(speed.getValue() / speed.getBaseValue() - 0.25) < 1e-6,
                "The worker applies the quarter-speed multiplier exactly once");
    }

    static void creativeStatuePick(GameTestHelper test) {
        var level = test.getLevel();
        var player = ColonyAdvancementGameTests.login(level, "ClockworkPickStatue");
        try {
            prepareFloor(test);
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            found(test, player);

            var originalId = UUID.randomUUID();
            var originalToken = UUID.randomUUID();
            var mining = Identifier.parse("clockwork_colonies:mine");
            var experience = java.util.Map.of(mining, 750);
            test.setBlock(STATUE, CoreContent.MINIATURE_STATUE.get().defaultBlockState()
                    .setValue(CopperGolemStatueBlock.POSE, CopperGolemStatueBlock.Pose.SITTING));
            var originalPos = test.absolutePos(STATUE);
            var original = (MiniatureStatueData) level.getBlockEntity(originalPos);
            original.seedDiscovery(originalId, originalToken, Component.literal("Juniper"), MechanicalTrait.REINFORCED_CHASSIS, experience);
            var originalTag = original.saveWithoutMetadata(level.registryAccess());
            originalTag.store("finish", WeatherState.CODEC, WeatherState.WEATHERED);
            originalTag.putBoolean("waxed", true);
            original.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), originalTag));

            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(STATUE.north())));
            player.connection.handlePickItemFromBlock(new ServerboundPickItemFromBlockPacket(originalPos, false));
            var plainPick = player.getItemInHand(HAND).copy();
            test.assertTrue(plainPick.is(CoreContent.MINIATURE_STATUE_ITEM.get()), "Middle-click selects a miniature statue");
            test.assertValueEqual(MiniatureStatueItem.finish(plainPick), WeatherState.WEATHERED, "The item keeps the finish");
            test.assertValueEqual(MiniatureStatueItem.pose(plainPick), CopperGolemStatueBlock.Pose.SITTING, "The item keeps the pose");

            player.setItemInHand(HAND, ItemStack.EMPTY);
            player.connection.handlePickItemFromBlock(new ServerboundPickItemFromBlockPacket(originalPos, true));
            var ctrlPick = player.getItemInHand(HAND).copy();
            test.assertTrue(ItemStack.isSameItemSameComponents(plainPick, ctrlPick), "Ctrl-middle-click copies only appearance");
            test.assertFalse(ctrlPick.has(DataComponents.BLOCK_ENTITY_DATA), "The copied item contains no source block entity data");

            var inside = STATUE.west();
            var outside = HALL.west(18);
            test.setBlock(outside.below(), Blocks.STONE);
            test.assertTrue(MiniatureStatueBlock.revivalSite(level, player, test.absolutePos(inside)) != null, "The first copy is inside the colony");
            test.assertTrue(MiniatureStatueBlock.revivalSite(level, player, test.absolutePos(outside)) == null, "The second copy is outside the colony");

            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setItemInHand(HAND, plainPick.copy());
            test.assertFalse(click(test, player, inside.below(), Direction.UP).consumesAction(), "Survival cannot turn a Creative copy into a golem");
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);

            var copies = new java.util.HashSet<UUID>();
            for (var target : java.util.List.of(inside, outside)) {
                player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(target.north())));
                player.setItemInHand(HAND, ctrlPick);
                test.assertTrue(click(test, player, target.below(), Direction.UP).consumesAction(), "The Creative copy places at " + target);
                var placed = (MiniatureStatueData) level.getBlockEntity(test.absolutePos(target));
                var saved = placed.saveWithoutMetadata(level.registryAccess());
                var copyId = saved.read("golem", UUIDUtil.CODEC).orElseThrow();
                var copyToken = saved.read("token", UUIDUtil.CODEC).orElseThrow();
                test.assertTrue(copies.add(copyId) && !copyId.equals(originalId), "Each placement creates a different golem");
                var record = GolemRecords.get(level).find(copyId, copyToken, GolemRecords.Form.STATUE);
                test.assertTrue(record != null && record.experience().isEmpty() && record.settlement().isEmpty(),
                        "The copy starts fresh without borrowed skills or colony membership");
                test.assertValueEqual(placed.finish(), WeatherState.WEATHERED, "The placed copy keeps the finish");
                test.assertTrue(placed.waxed(), "The placed copy keeps the wax coating");
                test.assertBlockProperty(target, CopperGolemStatueBlock.POSE, CopperGolemStatueBlock.Pose.SITTING);
            }
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(inside.north())));
            player.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
            test.assertTrue(click(test, player, inside, Direction.UP).consumesAction(), "Remove wax from the copy");
            var worker = scrape(test, player, inside);
            test.assertTrue(copies.contains(worker.getUUID()) && worker.membership() == Membership.ADMITTED,
                    "The copy revives and joins the colony as its own worker");
            test.assertValueEqual(original.discoveryExperience(), experience, "The original keeps its skills");
            test.assertValueEqual(original.saveWithoutMetadata(level.registryAccess()).read("golem", UUIDUtil.CODEC).orElseThrow(),
                    originalId, "The original keeps its identity");
            test.assertBlockPresent(CoreContent.MINIATURE_STATUE.get(), outside);
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    static void creativeStatueReuse(GameTestHelper test) {
        var player = player(test);
        prepareFloor(test);
        found(test, player);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        var item = ShrinkingMachineTests.portable(test, Component.literal("Juniper"));
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> {
            tag.store("finish", WeatherState.CODEC, WeatherState.WEATHERED);
            tag.store("pose", CopperGolemStatueBlock.Pose.CODEC, CopperGolemStatueBlock.Pose.SITTING);
        });
        var original = revive(test, player, item, STATUE);
        test.assertValueEqual(item.getCount(), 1, "Creative keeps the used item");
        var another = STATUE.south();
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setItemInHand(HAND, item);
        test.assertFalse(click(test, player, another.below(), Direction.UP).consumesAction(), "Survival cannot reuse a spent statue");
        test.assertBlockPresent(Blocks.AIR, another);

        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        test.assertTrue(click(test, player, another.below(), Direction.UP).consumesAction(), "Creative can reuse the retained appearance");
        test.assertBlockProperty(another, CopperGolemStatueBlock.POSE, CopperGolemStatueBlock.Pose.SITTING);
        var placed = (MiniatureStatueData) test.getLevel().getBlockEntity(test.absolutePos(another));
        test.assertValueEqual(placed.finish(), WeatherState.WEATHERED, "The fresh statue keeps the original finish");
        player.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
        var copy = scrape(test, player, another);
        test.assertTrue(original.isAlive() && !original.getUUID().equals(copy.getUUID()), "The fresh golem has its own identity");
        test.assertTrue(original.hasCustomName() && !copy.hasCustomName(), "The original keeps its name");
        test.succeed();
    }

    static void waitingAndUnregistered(GameTestHelper test) {
        var owner = player(test);
        prepareFloor(test);
        found(test, owner);
        MiniatureGolem first = null;
        MiniatureGolem waiting = null;
        for (int i = 0; i <= TownHallPlot.WORKER_CAPACITY; i++) {
            var golem = revive(test, owner, ShrinkingMachineTests.portable(test, Component.literal("Cog " + i)), STATUE.south(i));
            if (i == 0) {
                first = golem;
            }
            if (i == TownHallPlot.WORKER_CAPACITY) {
                waiting = golem;
            }
        }
        var outsider = player(test);
        var decorative = STATUE.east();
        outsider.setItemInHand(HAND, ShrinkingMachineTests.portable(test, Component.literal("Loose Cog")));
        test.assertTrue(click(test, outsider, decorative.below(), Direction.UP).consumesAction(), "Place a decorative statue");
        outsider.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
        test.assertTrue(click(test, outsider, decorative, Direction.UP).consumesAction(), "Scrape the decorative statue");
        test.assertBlockPresent(CoreContent.MINIATURE_STATUE.get(), decorative);
        test.assertValueEqual(outsider.getItemInHand(HAND).getDamageValue(), 0, "An unsuccessful revival does not wear the axe");
        test.assertValueEqual(waiting.membership(), Membership.WAITING, "Overflow golem revives waiting for space");
        test.assertFalse(waiting.isPushable(), "Waiting golems stay put");
        first.setWeatherState(WeatherState.OXIDIZED);
        first.freezeIntoMiniature(test.getLevel());
        MiniatureGolem queued = waiting;
        Vec3 waitingAt = queued.position();
        test.runAfterDelay(2, () -> {
            test.assertValueEqual(queued.membership(), Membership.WAITING, "A frozen worker still reserves its slot");
            test.assertValueEqual(queued.position(), waitingAt, "Overflow golem stays at its revival position");
            test.assertBlockPresent(CoreContent.MINIATURE_STATUE.get(), decorative);
            test.assertTrue(owner.gameMode.destroyBlock(test.absolutePos(STATUE)), "The owner can pick up a frozen worker");
            test.succeedWhen(() -> test.assertValueEqual(queued.membership(), Membership.ADMITTED, "Mining frees a slot for the queued worker"));
        });
    }

    private static void prepareFloor(GameTestHelper test) {
        for (BlockPos floor : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(6, 0, 6))) {
            test.setBlock(floor, Blocks.STONE);
        }
    }

    private static void found(GameTestHelper test, ServerPlayer player) {
        player.setItemInHand(HAND, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        test.assertTrue(click(test, player, HALL.below(), Direction.UP).consumesAction(), "Town Hall placement failed");
        test.assertTrue(TownHallData.get(test.getLevel()).forOwner(player.getUUID()) != null, "Town Hall registration failed");
    }

    private static MiniatureGolem revive(GameTestHelper test, ServerPlayer player, ItemStack item, BlockPos pos) {
        player.setItemInHand(HAND, item);
        test.assertTrue(click(test, player, pos.below(), Direction.UP).consumesAction(), "Portable statue placement failed");
        player.setItemInHand(HAND, new ItemStack(Items.IRON_AXE));
        return scrape(test, player, pos);
    }

    private static MiniatureGolem scrape(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        test.assertTrue(click(test, player, pos, Direction.UP).consumesAction(), "Axe revival failed");
        test.assertBlockPresent(Blocks.AIR, pos);
        var entities = test.getLevel().getEntitiesOfClass(MiniatureGolem.class, new AABB(test.absolutePos(pos)), Entity::isAlive);
        test.assertValueEqual(entities.size(), 1, "One living miniature at the statue location");
        return entities.getFirst();
    }

    private static ServerPlayer player(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "ClockworkRecruitment"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return player;
    }

    private static InteractionResult click(GameTestHelper test, ServerPlayer player, BlockPos relative, Direction side) {
        var pos = test.absolutePos(relative);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(HAND), HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), side, pos, false));
    }
}
