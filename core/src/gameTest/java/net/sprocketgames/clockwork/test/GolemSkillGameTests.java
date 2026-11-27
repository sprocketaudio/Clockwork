package net.sprocketgames.clockwork.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;
import static net.sprocketgames.clockwork.test.PhaseFiveGameTests.facility;

final class GolemSkillGameTests {
    private static final Identifier MINING = ClockworkColonies.id("mine");
    private static final Identifier HAULING = ClockworkColonies.id("hauling");
    private static final Identifier FARMING = ClockworkColonies.id("farm");
    private static final Identifier QUARRYING = ClockworkColonies.id("quarry");
    private static final Identifier LOGGING = ClockworkColonies.id("lumberyard");
    private static final BlockPos SECOND_STATUE = STATUE.south();

    private GolemSkillGameTests() {}

    static void progression(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test);
        var precise = recruit(test, player, STATUE, MechanicalTrait.PRECISE_GEARS);
        var efficient = recruit(test, player, SECOND_STATUE, MechanicalTrait.EFFICIENT_MECHANISMS);
        var thresholds = List.of(0, 100, 300, 750, 1500);
        for (int index = 0; index < thresholds.size(); index++) {
            int threshold = thresholds.get(index);
            test.assertValueEqual(ProfessionSkill.level(threshold), index + 1, "The threshold unlocks the next level");
            if (index > 0) {
                test.assertValueEqual(ProfessionSkill.level(threshold - 1), index, "The point below stays at the previous level");
            }
            trainTo(efficient, level, HAULING, threshold);
            var hauling = profile(test, player, efficient).skills().stream().filter(skill -> skill.id().equals(HAULING))
                    .findFirst().orElseThrow();
            test.assertValueEqual(((TranslatableContents) hauling.benefit().orElseThrow().getContents()).getArgs()[0],
                    12 * (index + 1), "Hauling publishes each level's capacity");
        }
        var future = profile(test, player, efficient).skills().stream().filter(skill -> skill.id().equals(MINING)).findFirst().orElseThrow();
        test.assertValueEqual(future.nextThreshold(), 100, "Untrained Mining shows the next threshold");
        test.assertValueEqual(future.extraDetails().size(), 2, "The tooltip includes the next benefit and the future Master trait");
        test.assertValueEqual(key(future.extraDetails().getLast()), "clockwork_core.golem.master_reward", "Prospector can be previewed");
        var checkpoints = List.of(0, 104, 302, 751, 1500);
        for (int index = 0; index < checkpoints.size(); index++) {
            int threshold = checkpoints.get(index);
            trainTo(efficient, level, MINING, threshold);
            test.assertValueEqual(efficient.workYield(level, MINING), index == 0 ? 1 : 2, "Each level applies its own yield cadence");
            if (index > 0 && index < 4) {
                trainTo(efficient, level, MINING, threshold + 1);
                test.assertValueEqual(efficient.workYield(level, MINING), 1, "Other cycles keep normal yield");
            }
        }
        test.assertTrue(efficient.hasMastery(level, MINING) && efficient.hasMastery(level, HAULING), "Master traits accumulate");
        test.assertValueEqual(efficient.workBonus(level, MINING, GolemBonus.WORK_SPEED), 20, "Prospector adds Mining speed");
        test.assertValueEqual(efficient.workBonus(level, QUARRYING, GolemBonus.WORK_SPEED), 0, "Prospector only applies when mining");
        for (var skill : List.of(MINING, QUARRYING, FARMING, LOGGING)) {
            test.assertValueEqual(efficient.workBonus(level, skill, GolemBonus.TOOL_SAVING), 10,
                    "Efficient Mechanisms protects every workplace tool without a mastery bonus");
        }
        test.assertValueEqual(efficient.workBonus(level, HAULING, GolemBonus.LOADED_SPEED), 20, "Swift Courier boosts a loaded hauler");
        test.assertValueEqual(efficient.professionExperience(level, FARMING), 0, "Skills progress independently");
        trainTo(efficient, level, FARMING, 1500);
        trainTo(efficient, level, QUARRYING, 1500);
        trainTo(efficient, level, LOGGING, 1500);
        test.assertValueEqual(efficient.workBonus(level, FARMING, GolemBonus.GROWTH_START), 2, "Green Thumb starts two stages ahead");
        test.assertValueEqual(efficient.workBonus(level, QUARRYING, GolemBonus.WORK_SPEED), 20, "Sure Strike speeds up quarrying");
        test.assertValueEqual(efficient.workBonus(level, LOGGING, GolemBonus.GROWTH_SPEED), 20, "Timberwise speeds up tree growth");
        var matureProfile = profile(test, player, efficient);
        test.assertValueEqual(matureProfile.traitTooltip().size(), 3, "The trait tooltip includes name, voice and effect");
        for (var skill : matureProfile.skills()) {
            if (skill.id().equals(ClockworkColonies.id("forge")) || skill.id().equals(ClockworkColonies.id("husbandry"))) {
                test.assertValueEqual(skill.level(), 1, "New professions are independent of existing skills");
                continue;
            }
            test.assertTrue(skill.level() == 5 && skill.progress() == 1, "Each mastered skill has a full bar");
            test.assertValueEqual(key(skill.extraDetails().getFirst()), "clockwork_core.golem.master_unlocked", "Mastery is visible");
        }

        trainTo(precise, level, MINING, 1509);
        test.assertValueEqual(precise.workYield(level, MINING), 3, "The Level 5 yield and Precise Gears stack");
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var mine = facility(test, MINE);
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(mine, precise.getUUID()), "Assign the Master Miner");
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        precise.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(mine)));
        test.startSequence().thenWaitUntil(() -> {
            test.assertValueEqual(mine.goodsCount(), 3, "All three output items enter Goods in one production cycle");
            test.assertValueEqual(precise.professionExperience(level, MINING), 1510, "Three items award only one XP");
        }).thenSucceed();
    }

    static void reinforcedCargo(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test);
        var worker = recruit(test, player, STATUE, MechanicalTrait.REINFORCED_CHASSIS);
        var ordinary = recruit(test, player, SECOND_STATUE, MechanicalTrait.HARDY_CONSTRUCTION);
        var site = new BlockPos(5, 1, 4);
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        place(test, player, site, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(facility(test, MINE), worker.getUUID()), "Assign the reinforced producer");
        test.assertTrue(data.assign(facility(test, site), ordinary.getUUID()), "Assign the ordinary producer");
        for (var producer : List.of(worker, ordinary)) {
            test.assertTrue(data.produce(level, producer.getUUID(), new ItemStack(Items.COAL, 12)), "Both workers can carry twelve");
        }
        test.assertFalse(data.produce(level, ordinary.getUUID(), new ItemStack(Items.COAL)), "Ordinary workers dispatch at twelve");
        test.assertTrue(data.produce(level, worker.getUUID(), new ItemStack(Items.COAL, 4)), "Reinforced workers accept four more");
        test.assertFalse(data.produce(level, worker.getUUID(), new ItemStack(Items.COAL)), "Reinforced workers dispatch at sixteen");
        test.assertValueEqual(data.cargoCount(worker.getUUID()), 16, "The reinforced worker carries all sixteen items");
        ordinary.recordActiveWork(level, 1200);
        test.assertValueEqual(ordinary.condition(level), 100, "Hardy Construction avoids the ordinary wear point");
        ordinary.recordActiveWork(level, 300);
        test.assertValueEqual(ordinary.condition(level), 99, "Hardy Construction wears after 1500 active ticks");
        var smooth = recruit(test, player, new BlockPos(4, 1, 10), MechanicalTrait.SMOOTH_GEARS);
        smooth.recordActiveWork(level, 1800);
        test.assertValueEqual(smooth.lubrication(level), 100, "Smooth Gears saves the ordinary lubrication point");
        smooth.recordActiveWork(level, 450);
        test.assertValueEqual(smooth.lubrication(level), 99, "Smooth Gears uses one point after 2250 active ticks");
        test.succeed();
    }

    static void migration(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var records = GolemRecords.get(level);
        var legacy = records.createPortable();
        var current = records.createPortable();
        server.getDataStorage().saveAndJoin();
        var world = server.getWorldPath(LevelResource.ROOT);
        var path = "clockwork_core/golems.dat";
        try {
            var saved = NbtIo.readCompressed(world.resolve("data").resolve(path), NbtAccounter.create(4 * 1024 * 1024));
            var old = saved.getListOrEmpty("data").stream().map(tag -> tag.asCompound().orElseThrow())
                    .filter(entry -> entry.read("id", UUIDUtil.CODEC).filter(legacy.id()::equals).isPresent())
                    .findFirst().orElseThrow();
            old.remove("mechanical_trait");
            old.remove("mastered");
            var xp = new net.minecraft.nbt.CompoundTag();
            xp.putInt(MINING.toString(), 1501);
            xp.putInt(FARMING.toString(), 415);
            old.put("experience", xp);
            var copy = Files.createTempDirectory(world, "trait-migration-");
            var file = copy.resolve(path);
            try {
                Files.createDirectory(file.getParent());
                NbtIo.writeCompressed(saved, file);
                MechanicalTrait migrated;
                try (var storage = new SavedDataStorage(copy, DataFixers.getDataFixer(), level.registryAccess())) {
                    var restored = GolemRecords.get(storage);
                    var updated = restored.find(legacy.id(), legacy.token(), GolemRecords.Form.PORTABLE);
                    test.assertTrue(updated != null && updated.startingTrait() != null, "An old identity receives a positive trait");
                    if (Math.floorMod(legacy.id().hashCode(), 3) == 1) {
                        test.assertValueEqual(updated.startingTrait(), MechanicalTrait.PRECISE_GEARS, "Preserve existing Precise Gears");
                    }
                    migrated = updated.startingTrait();
                    test.assertValueEqual(updated.experience().get(FARMING), 415, "Existing profession XP is retained");
                    test.assertTrue(updated.mastered().contains(MINING), "Retained XP can qualify for Mastery");
                    test.assertValueEqual(restored.find(current.id(), current.token(), GolemRecords.Form.PORTABLE).startingTrait(),
                            current.startingTrait(), "An already saved positive trait remains unchanged");
                    storage.saveAndJoin();
                }
                try (var storage = new SavedDataStorage(copy, DataFixers.getDataFixer(), level.registryAccess())) {
                    var updated = GolemRecords.get(storage).find(legacy.id(), legacy.token(), GolemRecords.Form.PORTABLE);
                    test.assertValueEqual(updated.startingTrait(), migrated, "Migrated traits stay stable on reload");
                    test.assertTrue(updated.mastered().contains(MINING), "Earned Mastery is still present on reload");
                }
            } finally {
                Files.deleteIfExists(file);
                Files.deleteIfExists(file.getParent());
                Files.deleteIfExists(copy);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        test.succeed();
    }

    static void masterWorkRates(GameTestHelper test) {
        var level = test.getLevel();
        var player = owner(test);
        var farmSite = new BlockPos(5, 1, 4);
        var quarrySite = MINE;
        var yardSite = new BlockPos(10, 1, 4);
        place(test, player, farmSite, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        place(test, player, quarrySite, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        place(test, player, yardSite, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var farm = facility(test, farmSite);
        var quarry = facility(test, quarrySite);
        var yard = facility(test, yardSite);
        var farmer = recruit(test, player, new BlockPos(4, 1, 5), MechanicalTrait.NIMBLE_MECHANISMS);
        var quarrier = recruit(test, player, STATUE);
        var logger = recruit(test, player, SECOND_STATUE);
        trainTo(farmer, level, FARMING, 1500);
        trainTo(quarrier, level, QUARRYING, 1500);
        trainTo(logger, level, LOGGING, 1500);
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(farm, farmer.getUUID()), "Assign the Master Farmer");
        test.assertTrue(data.assign(quarry, quarrier.getUUID()), "Assign the Master Quarrier");
        test.assertTrue(data.assign(yard, logger.getUUID()), "Assign the Master Logger");
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        stockGrowerTool(farm);
        quarry.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        yard.inventory().setItem(0, new ItemStack(Items.SPRUCE_SAPLING));
        stockGrowerTool(yard);
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        quarrier.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));
        logger.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(yard)));
        var start = new long[2];
        var firstGrowth = new long[1];
        var firstStone = new long[1];
        test.onEachTick(() -> {
            long now = level.getGameTime();
            if (start[0] == 0 && logger.getState() != net.minecraft.world.entity.animal.golem.CopperGolemState.IDLE) {
                start[0] = now;
            }
            if (start[1] == 0 && quarrier.getState() != net.minecraft.world.entity.animal.golem.CopperGolemState.IDLE) {
                start[1] = now;
            }
            if (firstGrowth[0] == 0 && yard.growth() > 0) {
                firstGrowth[0] = now;
            }
            if (firstStone[0] == 0 && quarrier.professionExperience(level, QUARRYING) > 1500) {
                firstStone[0] = now;
            }
        });
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(farm.growth(), 2, "The crop begins two stages ahead before the first timed step"))
                .thenExecute(() -> {
                    var speed = farmer.getAttribute(Attributes.MOVEMENT_SPEED);
                    test.assertTrue(Math.abs(speed.getValue() / speed.getBaseValue() - 1.10 * MiniatureGolem.SCALE) < 1e-6,
                            "Nimble boosts the scaled walking speed by 10%");
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(start[0] > 0 && firstGrowth[0] >= start[0] && firstGrowth[0] - start[0] < 30,
                            "Timberwise advances a tree before the ordinary 30 ticks of work");
                    test.assertTrue(start[1] > 0 && firstStone[0] >= start[1] && firstStone[0] - start[1] < 100,
                            "Sure Strike completes a cycle before the ordinary 100 ticks of work");
                })
                .thenWaitUntil(() -> test.assertValueEqual(farmer.professionExperience(level, FARMING), 1501, "The crop completes"))
                .thenExecute(() -> test.assertValueEqual(farm.growth(), 2, "The next crop also starts two stages ahead"))
                .thenSucceed();
    }

    private static MenuPlayer owner(GameTestHelper test) {
        var player = new MenuPlayer(test.getLevel(), "SkillTester");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        return player;
    }

    private static DetailsMenu profile(GameTestHelper test, MenuPlayer player, MiniatureGolem worker) {
        player.snapTo(worker.position().add(0, 0, -1));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.assertTrue(worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction(), "Open the golem profile");
        return (DetailsMenu) player.containerMenu;
    }

    private static String key(net.minecraft.network.chat.Component label) {
        return ((TranslatableContents) label.getContents()).getKey();
    }

    private static void trainTo(MiniatureGolem worker, ServerLevel level, Identifier skill, int experience) {
        for (int current = worker.professionExperience(level, skill); current < experience; current++) {
            worker.gainExperience(level, skill);
        }
    }
}
