package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.ProblemReporter;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityMarker;
import net.sprocketgames.clockwork.colonies.ForgeCatalog;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.MiniatureOutline;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallOptions;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;

import static net.sprocketgames.clockwork.test.PhaseFiveGameTests.facility;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class ColonyAdvancementGameTests {
    private static final BlockPos SHRINKER = new BlockPos(4, 1, 6);
    private static final BlockPos HAULER = new BlockPos(7, 1, 8);
    private static final BlockPos FARM_SITE = new BlockPos(5, 1, 4);
    private static final Identifier MINING = ClockworkColonies.id("mine");
    private static final Identifier FARMING = ClockworkColonies.id("farm");
    private static final List<Identifier> OTHER_TRADES = List.of(ClockworkColonies.id("quarry"),
            ClockworkColonies.id("lumberyard"), ClockworkColonies.id("hauling"));

    private ColonyAdvancementGameTests() {}

    static void earlyColony(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkAwards");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        test.assertFalse(progress(player, "root").isDone(), "Joining does not unlock the tab");
        test.assertFalse(progress(player, "small_beginnings").isDone(), "Founding requires a placement");
        test.assertFalse(progress(player, "honey_i_shrunk_the_golem").isDone(), "Shrinking requires the machine");
        test.assertFalse(progress(player, "an_honest_days_work").isDone(), "Staffing requires an assignment");

        test.setBlock(SHRINKER, CoreContent.SHRINKING_MACHINE.get());
        standAt(test, player, SHRINKER);
        use(test, player, SHRINKER, new ItemStack(Blocks.OXIDIZED_COPPER_GOLEM_STATUE));
        test.runAfterDelay(60, () -> {
            var shrinking = progress(player, "honey_i_shrunk_the_golem");
            test.assertTrue(shrinking.isDone() && progress(player, "root").isDone(), "Shrinking unlocks the tab and its own award");
            var firstShrink = shrinking.getFirstProgressDate();
            use(test, player, SHRINKER, new ItemStack(Blocks.OXIDIZED_COPPER_GOLEM_STATUE));
            test.runAfterDelay(60, () -> finishEarlyColony(test, player, firstShrink));
        });
    }

    private static void finishEarlyColony(GameTestHelper test, ServerPlayer player, java.time.Instant firstShrink) {
        var level = test.getLevel();
        var shrinking = progress(player, "honey_i_shrunk_the_golem");
        test.assertValueEqual(shrinking.getFirstProgressDate(), firstShrink, "Repeat production does not award the advancement again");
        test.assertFalse(progress(player, "small_beginnings").isDone(), "Shrinking does not count as founding");

        standAt(test, player, HALL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        test.assertTrue(progress(player, "small_beginnings").isDone(), "Founding grants Small Beginnings");
        standAt(test, player, MINE);
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        standAt(test, player, WAREHOUSE);
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        standAt(test, player, SHRINKER);
        var miner = recruit(test, player, STATUE);
        var hauler = recruit(test, player, HAULER);
        var mine = facility(test, MINE);
        var warehouse = facility(test, WAREHOUSE);
        var data = ColoniesData.get(level);
        test.assertFalse(progress(player, "an_honest_days_work").isDone(), "Placing a Mine and reviving a golem do not count as staffing");
        standAt(test, player, MINE);
        action(test, player, mine, "assign", miner.getUUID());
        test.assertTrue(progress(player, "an_honest_days_work").isDone(), "Successful Mine assignment grants the award");

        test.assertTrue(data.produce(level, miner.getUUID(), new ItemStack(Items.COAL)), "Queue a self-delivery");
        miner.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(warehouse)));
        test.assertTrue(data.deliver(level, miner.getUUID(), warehouse), "Deposit as a self-delivering producer");
        test.assertFalse(progress(player, "special_delivery").isDone(), "Producer self-delivery is not a hauler delivery");
        var mineEntrance = Vec3.atBottomCenterOf(ProducerWork.entrance(mine));
        miner.snapTo(mineEntrance);
        hauler.snapTo(mineEntrance.add(0.3, 0, 0));
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(data.produce(level, miner.getUUID(), new ItemStack(Items.COAL, 9)), "Queue actual cargo for the hauler");
        standAt(test, player, WAREHOUSE);
        use(test, player, WAREHOUSE, ItemStack.EMPTY);
        var menu = (WarehouseMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.change(player, menu.view().revision(), 0, Optional.of(hauler.getUUID())), "Assign a hauler");
        test.assertFalse(progress(player, "special_delivery").isDone(), "Assignment and queued cargo do not grant Special Delivery");
        test.assertFalse(progress(player, "fully_operational").isDone(), "Staffing alone does not count as operating");
        for (int delivery = 0; delivery < 999; delivery++) {
            hauler.recordCompletedWork(level, true);
        }
        test.assertFalse(progress(player, "express_delivery").isDone(), "999 trips do not qualify");
        assertSavedHistory(test, hauler, "deliveries", 999);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(progress(player, "special_delivery").isDone(), "The hauler physically delivers the cargo"))
                .thenExecute(() -> {
                    test.assertTrue(warehouse.inventory().countItem(Items.COAL) >= 10, "Cargo arrived in the real inventory");
                    test.assertTrue(progress(player, "express_delivery").isDone(), "The same hauler's 1,000th deposit earns the Goal");
                })
                .thenExecute(() -> {
                    test.assertFalse(progress(player, "fully_operational").isDone(), "An operating Mine and Warehouse are insufficient");
                    test.assertFalse(progress(player, "industrial_revolution").isDone(), "A working Mine and Warehouse do not cover all producer kinds");
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    static void professionMilestones(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkSkills");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        standAt(test, player, HALL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        standAt(test, player, MINE);
        place(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        standAt(test, player, FARM_SITE);
        place(test, player, FARM_SITE, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        standAt(test, player, WAREHOUSE);
        place(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        standAt(test, player, SHRINKER);
        var worker = recruit(test, player, STATUE);
        var other = recruit(test, player, HAULER);
        var mine = facility(test, MINE);
        var farm = facility(test, FARM_SITE);
        teach(other, level, MINING, 1500);
        teach(worker, level, MINING, 298);
        teach(worker, level, FARMING, 300);
        OTHER_TRADES.forEach(skill -> teach(worker, level, skill, 300));
        test.assertFalse(progress(player, "master_of_the_trade").isDone(), "Setting up XP does not grant an advancement");
        standAt(test, player, MINE);
        action(test, player, mine, "assign", worker.getUUID());
        for (int cycle = 0; cycle < 9_999; cycle++) {
            worker.recordCompletedWork(level, false);
        }
        test.assertFalse(progress(player, "retirement").isDone(), "9,999 cycles do not qualify");
        for (int change = 0; change < 19; change++) {
            worker.recordWorkplaceAssignment(player, (change % 2 == 0 ? farm : mine).id());
        }
        worker.recordWorkplaceAssignment(player, farm.id());
        test.assertFalse(progress(player, "its_not_a_phase").isDone(), "Choosing the same workplace does not count as a change");
        worker.recordWorkplaceAssignment(player, mine.id());
        test.assertTrue(progress(player, "its_not_a_phase").isDone(), "The same golem changed workplace 20 times");
        assertSavedHistory(test, worker, "workplace_changes", 20);
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        mine.inventory().setItem(1, new ItemStack(Items.TNT, 3));
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(mine)));

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, MINING), 299, "Complete one mining cycle"))
                .thenExecute(() -> {
                    test.assertFalse(progress(player, "jack_of_all_trades").isDone(),
                            "The other golem's Mining XP does not count toward this golem's five trades");
                    test.assertTrue(progress(player, "retirement").isDone(), "The 10,000th completed cycle earns the Challenge");
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, MINING), 300, "Reach Mining Level 3"))
                .thenExecute(() -> {
                    test.assertTrue(progress(player, "jack_of_all_trades").isDone(), "One golem at Level 3 in all five trades earns the Goal");
                    test.assertFalse(progress(player, "master_of_all_trades").isDone(), "Level 3 cannot earn the Level 5 Challenge");
                    teach(worker, level, MINING, 1499);
                    worker.setMaintenance(level, MaintenanceSettings.maxCondition(), MaintenanceSettings.maxLubrication());
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, MINING), 1500, "Reach Mining Level 5"))
                .thenExecute(() -> {
                    test.assertTrue(progress(player, "master_of_the_trade").isDone(), "A successful cycle at the Master threshold earns the Goal");
                    test.assertTrue(progress(player, "the_perfect_machine").isDone(), "A freshly made Master at full condition qualifies");
                    test.assertFalse(progress(player, "overqualified").isDone(), "Mining mastery alone is insufficient for Overqualified");
                    test.assertFalse(progress(player, "master_of_all_trades").isDone(), "Three other Level 3 skills are insufficient for mastery");
                    standAt(test, player, MINE);
                    action(test, player, mine, "release", null);
                    OTHER_TRADES.forEach(skill -> teach(worker, level, skill, 1500));
                    teach(worker, level, FARMING, 1499);
                    standAt(test, player, FARM_SITE);
                    action(test, player, farm, FARM_SITE, "assign", worker.getUUID());
                    test.assertTrue(progress(player, "overqualified").isDone(), "Assigning a Master Miner to a Level 1 Farm earns the award");
                    test.assertFalse(progress(player, "master_of_all_trades").isDone(), "An assignment does not complete the final skill");
                    use(test, player, FARM_SITE, new ItemStack(Items.WHEAT_SEEDS));
                    stockGrowerTool(farm);
                    farm.inventory().setItem(farm.kind().boneMealSlot(), new ItemStack(Items.BONE_MEAL, 4));
                    worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, FARMING), 1500,
                        "Complete a harvest after changing jobs"))
                .thenExecute(() -> {
                    test.assertTrue(progress(player, "master_of_all_trades").isDone(),
                            "A single golem with five Level 5 trades earns the Challenge");
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    static void maintenanceAndRoster(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkRepairs");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        standAt(test, player, HALL);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        standAt(test, player, SHRINKER);
        var first = recruit(test, player, STATUE);
        var second = recruit(test, player, STATUE.south());
        var third = recruit(test, player, STATUE.east());
        test.assertFalse(progress(player, "the_gangs_all_here").isDone(), "Three workers leave a vacancy");
        var fourth = recruit(test, player, STATUE.east().south());
        test.assertTrue(progress(player, "the_gangs_all_here").isDone(), "The fourth admission fills the Town Hall");

        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        var grease = ColoniesContent.LUBRICANT.get();
        service(player, first, new ItemStack(grease));
        test.assertFalse(progress(player, "a_well_greased_machine").isDone(), "An unused dose does not count");
        first.setMaintenance(level, 1, 0);
        first.recordActiveWork(level, 10_000);
        test.assertTrue(progress(player, "running_on_fumes").isDone(), "Running out of both maintenance reserves qualifies");
        test.assertFalse(progress(player, "against_all_odds").isDone(), "Breakdown alone is not a restart");
        service(player, first, new ItemStack(gear));
        test.assertTrue(progress(player, "against_all_odds").isDone(), "Manual restart consumes the assembly and earns the Goal");
        service(player, first, new ItemStack(grease));
        test.assertTrue(progress(player, "a_well_greased_machine").isDone(), "A real dose earns the award");

        for (int repair = 0; repair < 98; repair++) {
            first.setCondition(level, 1);
            service(player, first, new ItemStack(gear));
        }
        test.assertFalse(progress(player, "some_assembly_required").isDone(), "99 repairs are below the milestone");
        second.setCondition(level, 1);
        service(player, second, new ItemStack(gear));
        test.assertFalse(progress(player, "some_assembly_required").isDone(), "Repairs on a second golem do not contribute");
        first.setCondition(level, 1);
        service(player, first, new ItemStack(gear));
        test.assertTrue(progress(player, "some_assembly_required").isDone(), "The same golem's 100th repair earns the award");

        first.setCondition(level, 0);
        service(player, first, new ItemStack(gear));
        first.setCondition(level, 0);
        second.setCondition(level, 0);
        test.assertFalse(progress(player, "industrial_accident").isDone(), "Repeat breakdowns do not count as different golems");
        test.assertFalse(progress(player, "the_last_cog").isDone(), "Two golems are still running");
        third.setCondition(level, 0);
        test.assertTrue(progress(player, "industrial_accident").isDone(), "Three different breakdowns within a day qualify");
        test.assertTrue(progress(player, "the_last_cog").isDone(), "Only one of four registered machines remains operational");
        for (var golem : List.of(first, second, third)) {
            golem.setWeatherState(WeatherState.OXIDIZED);
        }
        test.assertFalse(progress(player, "the_green_mile").isDone(), "One unoxidized worker blocks the award");
        fourth.setWeatherState(WeatherState.OXIDIZED);
        test.assertTrue(progress(player, "the_green_mile").isDone(), "The whole registered roster is oxidized");
        level.getServer().getPlayerList().remove(player);
        test.succeed();
    }

    static void partyService(GameTestHelper test) {
        var level = test.getLevel();
        var owner = connectPlayer(level, "PartyMechanic");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var stationPos = new BlockPos(5, 1, 4);
        placeAt(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, owner, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        placeAt(test, owner, stationPos, new ItemStack(ColoniesContent.REPAIR_STATION_ITEM.get()));
        standAt(test, owner, SHRINKER);
        var worker = recruit(test, owner, STATUE);
        teach(worker, level, MINING, ProfessionSkill.minimumExperience(5));
        var gear = ColoniesContent.GEAR_ASSEMBLY.get();
        for (int i = 0; i < 99; i++) {
            worker.setCondition(level, 1);
            service(owner, worker, new ItemStack(gear));
        }
        PartyAwardChecks.verifyRecipients(owner, "the_perfect_machine", false);
        test.assertFalse(progress(owner, "some_assembly_required").isDone(), "The station must do the hundredth repair");
        var mine = facility(test, MINE);
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(mine)));
        test.assertTrue(ColoniesData.get(level).assign(mine, worker.getUUID()), "Assign the worker before its station visit");
        standAt(test, owner, stationPos);
        use(test, owner, stationPos, new ItemStack(gear));
        use(test, owner, stationPos, new ItemStack(ColoniesContent.LUBRICANT.get()));
        worker.setMaintenance(level, 15, 0);
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(facility(test, stationPos).inventory().isEmpty(), "The station consumes both supplies"))
                .thenExecute(() -> {
                    PartyAwardChecks.verifyRecipients(owner, "a_well_greased_machine", true);
                    PartyAwardChecks.verifyRecipients(owner, "some_assembly_required", true);
                    PartyAwardChecks.verifyRecipients(owner, "the_perfect_machine", true);
                    level.getServer().getPlayerList().remove(owner);
                }).thenSucceed();
    }

    static void spinningGolems(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkSpins");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        for (var pos : List.of(new BlockPos(1, 1, 6), new BlockPos(1, 1, 8), new BlockPos(1, 1, 10), new BlockPos(1, 1, 12))) {
            recruit(test, player, pos);
        }
        for (var pos : List.of(STATUE, STATUE.south(), STATUE.east(), STATUE.east().south())) {
            recruit(test, player, pos);
        }
        test.assertFalse(progress(player, "not_a_single_brain_cell").isDone(), "Four waiting golems are insufficient");
        recruit(test, player, STATUE.east(2));
        test.assertTrue(progress(player, "not_a_single_brain_cell").isDone(), "Five nearby golems waiting for the same colony qualify");
        level.getServer().getPlayerList().remove(player);
        test.succeed();
    }

    static void compactTerritory(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkCompactTerritory");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var hallPos = new BlockPos(5, 1, 5);
        var minePos = new BlockPos(5, 1, 3);
        var farmPos = new BlockPos(3, 1, 3);
        var storePos = new BlockPos(8, 1, 3);
        var quarryPos = new BlockPos(3, 1, 7);
        var yardPos = new BlockPos(8, 1, 7);
        placeAt(test, player, hallPos, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var halls = TownHallData.get(level);
        var origin = test.absolutePos(hallPos);
        var hall = halls.at(level, origin);
        var center = origin.offset(1, 0, 1);
        assertBoundary(test, hall, center, 9);
        test.assertFalse(halls.canFound(level, origin.east(14), UUID.randomUUID()), "Reserved territories cannot overlap");
        test.assertTrue(halls.canFound(level, origin.east(15), UUID.randomUUID()), "A second colony can start 15 blocks away");

        // The right-hand tiles of this Warehouse would extend one block past the Level 1 border.
        var edge = new BlockPos(10, 1, 3);
        standAt(test, player, edge);
        var hit = test.absolutePos(edge.below());
        var stack = new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.assertFalse(player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(hit.getCenter(), net.minecraft.core.Direction.UP, hit, false))
                .consumesAction(), "Cannot place a building with just part of its footprint inside the territory");
        test.assertBlockPresent(Blocks.AIR, edge);

        placeAt(test, player, minePos, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        placeAt(test, player, farmPos, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        placeAt(test, player, storePos, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        placeAt(test, player, quarryPos, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        placeAt(test, player, yardPos, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        standAt(test, player, hallPos);
        var miner = recruit(test, player, new BlockPos(6, 1, 2));
        var farmer = recruit(test, player, new BlockPos(4, 1, 5));
        var quarrier = recruit(test, player, new BlockPos(3, 1, 6));
        var logger = recruit(test, player, new BlockPos(9, 1, 6));
        var data = ColoniesData.get(level);
        var mine = facility(test, minePos);
        var storage = facility(test, storePos);
        test.assertTrue(data.assign(mine, miner.getUUID()) && data.assign(facility(test, farmPos), farmer.getUUID())
                && data.assign(facility(test, quarryPos), quarrier.getUUID()), "The 9x9 plot fits three staffed producers and a Warehouse");
        train(level, miner, MINING, 2);
        upgradeWorkplace(test, player, minePos, miner, storage, 2);
        standAt(test, player, hallPos);
        completeStability(level, hall);
        use(test, player, hallPos, new ItemStack(CoreContent.WORKPLACE_UPGRADE_KIT_2.get()));
        hall = halls.settlement(hall.id());
        assertBoundary(test, hall, center, 12);

        var forgePos = new BlockPos(8, 1, 5);
        placeAt(test, player, forgePos, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var forge = facility(test, forgePos);
        var smith = recruit(test, player, forgePos.east());
        var hauler = recruit(test, player, new BlockPos(7, 1, 4));
        test.assertTrue(data.assign(facility(test, yardPos), logger.getUUID()) && data.assign(forge, smith.getUUID()),
                "The colony can staff five producers in the Level 2 boundary");
        assignHauler(test, player, storePos, hauler);
        train(level, miner, MINING, 5);
        train(level, farmer, FARMING, 3);
        train(level, quarrier, ClockworkColonies.id("quarry"), 3);
        upgradeWorkplace(test, player, minePos, miner, storage, 3);
        upgradeWorkplace(test, player, farmPos, farmer, storage, 3);
        completeForgeMilestone(level, forge);
        standAt(test, player, hallPos);
        completeStability(level, hall);
        use(test, player, hallPos, new ItemStack(CoreContent.WORKPLACE_UPGRADE_KIT_3.get()));
        hall = halls.settlement(hall.id());
        assertBoundary(test, hall, center, 15);

        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        test.succeedWhen(() -> test.assertTrue(storage.inventory().countItem(Items.COAL)
                + storage.inventory().countItem(Items.RAW_COPPER) > 0, "A miner can work and deliver in the compact colony"));
    }

    private static void assertBoundary(GameTestHelper test, TownHallData.Settlement hall, BlockPos center, int size) {
        test.assertValueEqual(hall.territory(), size, "Usable territory at Level " + hall.level());
        int min = -size / 2;
        int max = min + size - 1;
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                var column = center.offset(x, 0, z);
                boolean inside = x >= min && x <= max && z >= min && z <= max;
                boolean border = inside && (x == min || x == max || z == min || z == max);
                test.assertValueEqual(hall.contains(column), inside, "Eligibility matches the territory at " + x + ", " + z);
                test.assertValueEqual(TrailGameTests.edges(test.getLevel(), column) != 0, border,
                        "Visible fence matches the territory at " + x + ", " + z);
            }
        }
    }

    static void settlementMilestones(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkEmpire");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var quarryPos = new BlockPos(9, 1, 4);
        var yardPos = new BlockPos(1, 1, 10);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        placeAt(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        placeAt(test, player, FARM_SITE, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        placeAt(test, player, quarryPos, new ItemStack(ColoniesContent.QUARRY_ITEM.get()));
        placeAt(test, player, yardPos, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var mine = facility(test, MINE);
        var farm = facility(test, FARM_SITE);
        var quarry = facility(test, quarryPos);
        var yard = facility(test, yardPos);
        standAt(test, player, SHRINKER);
        var miner = recruit(test, player, STATUE);
        var farmer = recruit(test, player, STATUE.south());
        var quarrier = recruit(test, player, STATUE.west());
        var logger = recruit(test, player, STATUE.west().north());
        var data = ColoniesData.get(level);
        test.assertTrue(data.assign(mine, miner.getUUID()) && data.assign(farm, farmer.getUUID()), "Staff the first two producers");
        standAt(test, player, HALL);
        var halls = TownHallData.get(level);
        var hall = halls.at(level, test.absolutePos(HALL));
        var center = test.absolutePos(HALL).offset(1, 0, 1);
        test.assertTrue(TrailGameTests.edges(level, center.north(16)) != 0 && TrailGameTests.edges(level, center.north(32)) == 0,
                "The first fence marks the usable territory only");
        var firstKit = new ItemStack(CoreContent.WORKPLACE_UPGRADE_KIT_2.get());
        completeStability(level, hall);
        useUpgrade(test, player, HALL, firstKit, false, player);
        test.assertValueEqual(firstKit.getCount(), 1, "The old two-producer checklist cannot unlock Level 2");
        test.assertValueEqual(halls.stabilityTicks(hall.id()), 0, "Missing requirements reset stability");
        var storage = facility(test, WAREHOUSE);
        test.assertTrue(data.assign(quarry, quarrier.getUUID()), "Staff the third producer");
        train(level, miner, MINING, 2);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 11,
                "The upgrade stays unchecked until the colony has a Level 2 workplace");
        upgradeWorkplace(test, player, MINE, miner, storage, 2);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 15, "Every Level 2 requirement is met");
        useUpgrade(test, player, HALL, firstKit, false, player);
        test.assertValueEqual(firstKit.getCount(), 1, "Completing the checklist starts the timer");
        completeStability(level, hall);
        var observer = login(level, "UpgradeObserver");
        try {
            standAt(test, observer, HALL.south(3));
            useUpgrade(test, player, HALL, firstKit, true, player, observer);
        } finally {
            level.getServer().getPlayerList().remove(observer);
        }
        test.assertTrue(firstKit.isEmpty(), "A successful upgrade uses one kit");
        var towerKit = new ItemStack(CoreContent.WORKPLACE_UPGRADE_KIT_3.get(), 2);
        var levelTwo = halls.settlement(hall.id());
        test.assertValueEqual(levelTwo.level(), 2, "A qualified Town Hall can be upgraded to Level 2");
        test.assertTrue(TrailGameTests.edges(level, center.north(16)) == 0 && TrailGameTests.edges(level, center.north(24)) != 0,
                "The Level 2 fence replaces the Level 1 perimeter");
        test.assertFalse(progress(player, "a_clockwork_empire").isDone(), "Level 2 cannot earn the capstone");
        test.assertValueEqual(halls.stabilityTicks(hall.id()), 0, "Level 3 has its own stability period");
        use(test, player, HALL, towerKit);
        test.assertValueEqual(towerKit.getCount(), 2, "An unqualified upgrade does not consume the payment");
        test.assertTrue(data.assign(yard, logger.getUUID()), "Staff the fourth producer");
        var forgePos = new BlockPos(9, 1, 6);
        placeAt(test, player, forgePos, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var forge = facility(test, forgePos);
        var smith = recruit(test, player, new BlockPos(8, 1, 6));
        var hauler = recruit(test, player, new BlockPos(10, 1, 9));
        test.assertValueEqual(hallChecks(test, player, HALL).checklist().size(), 6, "Level 3 shows all six requirements");
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 0, "Four producers and an unstaffed Warehouse are insufficient");
        test.assertTrue(data.assign(forge, smith.getUUID()), "Staff the fifth producer");
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 1, "Five staffed producers tick their own row");
        assignHauler(test, player, WAREHOUSE, hauler);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 3, "Assigning a hauler ticks the Warehouse row");
        upgradeWorkplace(test, player, MINE, miner, storage, 3);
        upgradeWorkplace(test, player, FARM_SITE, farmer, storage, 3);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 7, "Two Level 3 workplaces tick their own row");
        train(level, miner, MINING, 5);
        train(level, miner, FARMING, 3);
        train(level, farmer, FARMING, 3);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 39,
                "One Master ticks the Master row, but two trained golems with three skills cannot tick the skilled roster");
        train(level, quarrier, ClockworkColonies.id("quarry"), 3);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 55,
                "The Master counts towards the three distinct golems");
        completeStability(level, levelTwo);
        useUpgrade(test, player, HALL, towerKit, false, player);
        test.assertValueEqual(towerKit.getCount(), 2, "A full timer cannot bypass the missing Forge milestone");
        completeForgeMilestone(level, forge);
        test.assertValueEqual(hallChecks(test, player, HALL).checklistState().checked(), 63, "Every Level 3 requirement is met");
        useUpgrade(test, player, HALL, towerKit, false, player);
        test.assertValueEqual(towerKit.getCount(), 2, "Level 3 still needs its own full stability period");
        completeStability(level, levelTwo);
        var tower = TownHallBlock.forStage(test.getBlockState(HALL), TownHallPlot.Stage.TOWER);
        var layout = TownHallPlot.Stage.TOWER.layout(true);
        var rotation = TownHallBlock.rotation(tower);
        var corner = HALL.offset(layout.footprintWidth(rotation) - 1, 0, layout.footprintDepth(rotation) - 1);
        test.setBlock(corner, Blocks.STONE);
        useUpgrade(test, player, HALL, towerKit, false, player);
        test.assertValueEqual(towerKit.getCount(), 2, "A blocked third strip keeps the upgrade payment");
        test.assertValueEqual(halls.settlement(hall.id()).level(), 2, "A blocked plot keeps the Hall at Level 2");
        test.assertFalse(test.getBlockState(HALL).getValue(TownHallBlock.TOWER), "The tower stays off the blocked plot");
        test.assertBlockPresent(Blocks.STONE, corner);
        test.assertFalse(progress(player, "a_clockwork_empire").isDone(), "A blocked upgrade cannot award the capstone");
        test.setBlock(corner, Blocks.AIR);
        var installer = PartyAwardChecks.memberOrSelf(player);
        installer.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        standAt(test, installer, HALL);
        useUpgrade(test, installer, HALL, towerKit, true, installer);
        var levelThree = halls.settlement(hall.id());
        test.assertValueEqual(levelThree.level(), 3, "The qualifying upgrade reaches Level 3");
        test.assertValueEqual(levelThree.territory(), 64, "Level 3 uses the reserved boundary");
        test.assertTrue(TrailGameTests.edges(level, center.north(24)) == 0 && TrailGameTests.edges(level, center.north(32)) != 0,
                "The Level 3 fence moves to the new usable perimeter");
        test.assertValueEqual(levelThree.workerCapacity(), 12, "Level 3 expands worker capacity");
        int tiles = 0;
        for (var tile : TownHallBlock.tiles(HALL, test.getBlockState(HALL))) {
            test.assertBlockProperty(tile, TownHallBlock.TOWER, true);
            test.assertValueEqual(TownHallBlock.origin(test.absolutePos(tile), test.getBlockState(tile)), hall.location().origin(),
                    "Tower tiles retain the Hall's origin");
            tiles++;
        }
        test.assertValueEqual(tiles, 6, "Level 3 occupies six blocks");
        test.assertValueEqual(TownHallPlot.Stage.TOWER.hangingBell, new Vec3(9.5, 11, 7.5), "The bell sits centred below the tower roof");
        test.assertTrue(progress(player, "a_clockwork_empire").isDone(), "The actual final upgrade grants the Challenge");
        use(test, player, HALL, towerKit);
        test.assertValueEqual(towerKit.getCount(), 1, "Further upgrade attempts keep the kit");

        test.assertFalse(progress(player, "industrial_revolution").isDone(), "Placing and staffing everything is insufficient");
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        quarry.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        farm.inventory().setItem(0, new ItemStack(Items.WHEAT_SEEDS));
        stockGrowerTool(farm);
        for (var kind : List.of(mine, quarry, farm)) {
            kind.inventory().setItem(1, new ItemStack(kind == farm ? Items.BONE_MEAL : Items.TNT, 4));
        }
        miner.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(mine)));
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        quarrier.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(quarry)));
        logger.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(yard)));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(miner.professionExperience(level, MINING) > 0
                        && farmer.professionExperience(level, FARMING) > 0
                        && quarrier.professionExperience(level, ClockworkColonies.id("quarry")) > 0, "Three producers complete real work"))
                .thenExecute(() -> {
                    test.assertFalse(progress(player, "industrial_revolution").isDone(), "Three successful producers are insufficient");
                    yard.inventory().setItem(0, new ItemStack(Items.OAK_SAPLING));
                    stockGrowerTool(yard);
                    yard.inventory().setItem(yard.kind().boneMealSlot(), new ItemStack(Items.BONE_MEAL, 4));
                })
                .thenWaitUntil(() -> test.assertTrue(progress(player, "industrial_revolution").isDone(), "The Lumberyard harvest completes the fourth producer type"))
                .thenExecute(() -> {
                    test.assertFalse(progress(player, "fully_operational").isDone(), "The four starter producers are insufficient");
                    checkFullyOperational(test, player);
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    private static void checkFullyOperational(GameTestHelper test, ServerPlayer player) {
        var level = test.getLevel();
        standAt(test, player, WAREHOUSE);
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(WAREHOUSE)), "Remove the Warehouse");
        var penPos = new BlockPos(1, 1, 5);
        placeAt(test, player, penPos, new ItemStack(ColoniesContent.HUSBANDRY_ITEM.get()));
        var keeper = recruit(test, player, new BlockPos(2, 1, 4));
        standAt(test, player, penPos);
        var pen = facility(test, penPos);
        action(test, player, pen, penPos, "assign", keeper.getUUID());
        test.assertFalse(progress(player, "fully_operational").isDone(), "All six staffed producers still need a Warehouse");

        var storage = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(test.absolutePos(WAREHOUSE)).inflate(1),
                item -> item.getItem().is(ColoniesContent.WAREHOUSE_ITEM.get())).getFirst();
        placeAt(test, player, WAREHOUSE, storage.getItem().copy());
        storage.discard();
        test.assertTrue(progress(player, "fully_operational").isDone(), "A newly placed Warehouse completes the staffed roster");

        var award = level.getServer().getAdvancements().get(ClockworkColonies.id("fully_operational"));
        for (var criterion : award.value().criteria().keySet()) {
            player.getAdvancements().revoke(award, criterion);
        }
        standAt(test, player, penPos);
        action(test, player, pen, penPos, "release", keeper.getUUID());
        test.assertFalse(progress(player, "fully_operational").isDone(), "A placed but unstaffed producer is insufficient");
        action(test, player, pen, penPos, "assign", keeper.getUUID());
        test.assertTrue(progress(player, "fully_operational").isDone(), "Assigning the last producer completes the roster");
    }

    static void forgeWorkshop(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkForge");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        placeAt(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var forge = facility(test, MINE);
        var warehouse = facility(test, WAREHOUSE);
        var worker = recruit(test, player, STATUE);
        Identifier metallurgy = ClockworkColonies.id("forge");
        var marker = (FacilityMarker) level.getBlockEntity(forge.plot().origin());
        var capture = forge.kind().structure().blocks();
        test.assertValueEqual(capture.values().stream().filter(state -> state.is(Blocks.BLAST_FURNACE)).count(), 2L,
                "The captured Forge has two blast furnaces");
        test.assertValueEqual(capture.values().stream().filter(state -> state.is(Blocks.LAVA)).count(), 2L,
                "The captured lava stays in the miniature");
        var copper = ForgeCatalog.resolve(level, new ItemStack(Items.RAW_COPPER)).orElseThrow();
        test.assertTrue(copper.output().is(Items.COPPER_INGOT), "Use the installed copper recipe");
        test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(Items.RAW_IRON)).orElseThrow().output().is(Items.IRON_INGOT), "Resolve iron");
        test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(Items.RAW_GOLD)).orElseThrow().output().is(Items.GOLD_INGOT), "Resolve gold");
        for (var rawMaterial : List.of(Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD)) {
            test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(rawMaterial)).orElseThrow().scalesWithLevel(),
                    "Raw metals receive the level bonus automatically");
        }
        test.assertFalse(ForgeCatalog.resolve(level, new ItemStack(Items.SAND)).orElseThrow().scalesWithLevel(),
                "Sand yields the recipe output without a level bonus");
        test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(Items.COBBLESTONE)).isEmpty(),
                "The Forge does not accept cobblestone by default");
        var ordinary = ForgeCatalog.resolve(level, new ItemStack(Items.CLAY_BALL)).orElseThrow();
        test.assertValueEqual(ordinary.output().getCount(), 2, "Explicit pack recipes keep their authored output count");
        test.assertFalse(ordinary.scalesWithLevel(), "An ordinary non-ore input keeps its recipe yield");
        for (var invalid : List.of(Items.POTATO, Items.ANCIENT_DEBRIS, Items.OAK_PLANKS)) {
            test.assertTrue(ForgeCatalog.resolve(level, new ItemStack(invalid)).isEmpty(), "Ignore undeclared, missing and unsupported recipes");
        }
        standAt(test, player, MINE);
        use(test, player, MINE, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        test.assertTrue(menu.getSlot(1).mayPlace(new ItemStack(Items.RAW_COPPER)), "The Forge accepts valid material");
        test.assertFalse(menu.getSlot(1).mayPlace(new ItemStack(Items.POTATO)), "The Forge refuses an unapproved material");
        test.assertTrue(!menu.getSlot(2).isActive() && !menu.getSlot(3).isActive(), "Level 1 has one input slot");
        for (var fuel : List.of(Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK)) {
            test.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(fuel)), "The Forge accepts approved fuel");
        }
        test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.COPPER_INGOT)), "The Forge refuses non-fuel");
        test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.LAVA_BUCKET)), "The Forge refuses fuel that returns a container");
        test.assertTrue(menu.getSlot(4).mayPlace(new ItemStack(Items.BLAZE_POWDER)), "Blaze powder has its own slot");
        forge.inventory().setItem(1, new ItemStack(Items.RAW_COPPER, 2));
        forge.inventory().setItem(0, new ItemStack(Items.COAL_BLOCK));

        test.startSequence()
                .thenExecuteAfter(copper.cookingTicks() + 5, () -> {
                    test.assertValueEqual(forge.inventory().countItem(Items.RAW_COPPER), 2, "An unstaffed Forge consumes nothing");
                    test.assertFalse(marker.active(), "An unstaffed Forge does not fire");
                    test.assertFalse(progress(player, "forged_in_copper").isDone(), "Stock and placement do not award the advancement");
                    action(test, player, forge, MINE, "assign", worker.getUUID());
                    worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(forge)));
                })
                .thenWaitUntil(() -> test.assertValueEqual(worker.professionExperience(level, metallurgy), 1, "The active Metallurgist completes a recipe"))
                .thenExecute(() -> {
                    test.assertValueEqual(forge.inventory().countItem(Items.RAW_COPPER), 1, "One input was consumed");
                    test.assertTrue(marker.active(), "Smelting fires both furnaces and the chimney");
                    var position = worker.blockPosition();
                    test.assertTrue(net.sprocketgames.clockwork.colonies.FacilityBlock.find(level, position, level.getBlockState(position)) == forge,
                            "The Metallurgist works inside the Forge");
                    test.assertTrue(forge.inventory().getItem(0).isEmpty(), "The first cycle consumes one coal block");
                    test.assertTrue(progress(player, "forged_in_copper").isDone(), "Successful ingot production grants the award");
                    test.assertTrue(forge.experience() > 0, "Forge XP is independent of personal Metallurgy XP");
                    standAt(test, player, MINE);
                    useUpgrade(test, player, MINE, new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_2.get()), true, player);
                    test.assertValueEqual(forge.level(), 2, "The standard Workplace Upgrade Kit upgrades the Forge");
                    var activeMenu = (WorkplaceMenu) player.containerMenu;
                    activeMenu.broadcastChanges();
                    test.assertTrue(activeMenu.getSlot(2).isActive() && !activeMenu.getSlot(3).isActive(), "Level 2 unlocks exactly one more input");
                    forge.inventory().setItem(2, new ItemStack(Items.RAW_COPPER));
                    activeMenu.broadcastChanges();
                    int copperCount = activeMenu.view().outputs().stream().filter(output -> output.item() == Items.COPPER_INGOT)
                            .findFirst().orElseThrow().count();
                    test.assertValueEqual(copperCount, 4, "Duplicate slot output totals are combined in the preview");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        var restored = ColoniesData.get(disk).facility(forge.id());
                        test.assertValueEqual(restored.level(), 2, "Forge level persists");
                        test.assertValueEqual(restored.worker(), worker.getUUID(), "Forge assignment persists");
                        test.assertValueEqual(restored.inventory().countItem(Items.RAW_COPPER), 2, "Both stocked slots persist");
                        test.assertTrue(restored.canSmelt(level), "Heat from the consumed coal block persists");
                    }
                })
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.COPPER_INGOT), 5,
                        "The worker delivers one Level 1 ingot and four Level 2 ingots from three raw copper"))
                .thenExecute(() -> {
                    test.assertValueEqual(worker.professionExperience(level, metallurgy), 2, "Each successful cycle awards one XP");
                    test.assertValueEqual(forge.experience(), 1L, "Two inputs in the same cycle award only one facility XP");
                    forge.inventory().setItem(1, new ItemStack(Items.CLAY_BALL));
                })
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.BRICK), 2,
                        "The ordinary recipe keeps its normal count at Level 2"))
                .thenExecute(() -> {
                    standAt(test, player, MINE);
                    var upgradeKit = new ItemStack(ColoniesContent.WORKPLACE_UPGRADE_KIT_3.get(), 2);
                    useUpgrade(test, player, MINE, upgradeKit, true, player);
                    test.assertValueEqual(upgradeKit.getCount(), 1, "The Forge uses one kit");
                    test.assertValueEqual(forge.level(), 3, "A second standard kit reaches Level 3");
                    useUpgrade(test, player, MINE, upgradeKit, false, player);
                    test.assertValueEqual(upgradeKit.getCount(), 1, "A max-level Forge keeps the kit");
                    var activeMenu = (WorkplaceMenu) player.containerMenu;
                    activeMenu.broadcastChanges();
                    test.assertTrue(activeMenu.getSlot(3).isActive(), "Level 3 unlocks the final input slot");
                    forge.inventory().setItem(1, new ItemStack(Items.RAW_GOLD));
                    forge.inventory().setItem(2, new ItemStack(Items.CLAY_BALL));
                    forge.inventory().setItem(3, new ItemStack(Items.RAW_IRON));
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(warehouse.inventory().countItem(Items.GOLD_INGOT), 3, "Gold multiplication and delivery");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.IRON_INGOT), 3, "Iron multiplication and delivery");
                    test.assertValueEqual(warehouse.inventory().countItem(Items.BRICK), 4, "The pack recipe retains its normal count at Level 3");
                })
                .thenExecute(() -> {
                    test.assertValueEqual(worker.professionExperience(level, metallurgy), 4, "Yield scales independently of XP");
                    int heat = ((Number) forgeField(forge, "forgeHeat")).intValue();
                    int gold = ForgeCatalog.resolve(level, new ItemStack(Items.RAW_GOLD)).orElseThrow().cookingTicks();
                    int iron = ForgeCatalog.resolve(level, new ItemStack(Items.RAW_IRON)).orElseThrow().cookingTicks();
                    int clay = ForgeCatalog.resolve(level, new ItemStack(Items.CLAY_BALL)).orElseThrow().cookingTicks();
                    int coalBlock = ForgeCatalog.fuelTicks(level, new ItemStack(Items.COAL_BLOCK));
                    test.assertValueEqual(heat, coalBlock - (3 * copper.cookingTicks() + gold + iron + 2 * clay),
                            "The coal block pays the full cost of every recipe in all four batches");
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    static void forgeInterruption(GameTestHelper test) {
        var level = test.getLevel();
        var player = connectPlayer(level, "ClockworkForgePause");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        placeAt(test, player, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var forge = facility(test, MINE);
        var warehouse = facility(test, WAREHOUSE);
        var apprentice = recruit(test, player, STATUE);
        var master = recruit(test, player, STATUE.south());
        var metallurgy = ClockworkColonies.id("forge");
        teach(master, level, metallurgy, 1500);
        test.assertTrue(master.hasMastery(level, metallurgy), "Level 5 earns Master Metallurgist");
        test.assertValueEqual(master.workBonus(level, metallurgy, GolemBonus.FUEL_SAVING), 20, "Mastery saves fuel on 20% of completed batches");
        for (int slot = 0; slot < warehouse.inventory().getContainerSize(); slot++) {
            warehouse.inventory().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        standAt(test, player, MINE);
        action(test, player, forge, MINE, "assign", apprentice.getUUID());
        apprentice.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(forge)));
        forge.inventory().setItem(0, new ItemStack(Items.COAL_BLOCK));
        forge.inventory().setItem(1, new ItemStack(Items.RAW_COPPER));
        forge.inventory().setItem(4, new ItemStack(Items.BLAZE_POWDER));

        var data = ColoniesData.get(level);
        var firstWork = new java.util.concurrent.atomic.AtomicLong();
        var beforeSpeedSample = new java.util.concurrent.atomic.AtomicLong();
        var savedWorker = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    firstWork.set(forgeWorkDone(forge));
                    test.assertTrue(firstWork.get() > 0, "An active worker made partial progress");
                    test.assertTrue(!forge.inventory().getItem(0).isEmpty() && !forge.inventory().getItem(1).isEmpty()
                            && !forge.inventory().getItem(4).isEmpty(), "The cycle has not consumed stock prematurely");
                    test.assertValueEqual(forge.experience(), 0L, "Work in progress awards no XP");
                    var server = level.getServer();
                    server.getDataStorage().saveAndJoin();
                    try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"),
                            DataFixers.getDataFixer(), level.registryAccess())) {
                        test.assertValueEqual(forgeWorkDone(ColoniesData.get(disk).facility(forge.id())), firstWork.get(),
                                "Exact in-progress smelting work survives reload");
                    }
                    apprentice.saveWithoutId(savedWorker);
                    apprentice.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                })
                .thenExecuteAfter(28, () -> {
                    test.assertValueEqual(forgeWorkDone(forge), firstWork.get(), "An unloaded worker makes no progress");
                    var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
                    restored.setUUID(apprentice.getUUID());
                    restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), savedWorker.buildResult()));
                    test.assertTrue(level.addFreshEntity(restored), "Reload the worker");
                    standAt(test, player, MINE);
                    action(test, player, forge, MINE, "release", null);
                    // A master still requires stock sufficient to pay for the batch.
                    forge.inventory().setItem(0, ItemStack.EMPTY);
                    action(test, player, forge, MINE, "assign", master.getUUID());
                    master.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(forge)));
                })
                .thenExecuteAfter(30, () -> {
                    test.assertValueEqual(forgeWorkDone(forge), firstWork.get(), "A master cannot continue a batch without usable heat or fuel");
                    forge.inventory().setItem(0, new ItemStack(Items.COAL_BLOCK));
                })
                .thenWaitUntil(() -> test.assertTrue(forgeWorkDone(forge) > firstWork.get(), "The master resumes work at the furnaces"))
                .thenExecute(() -> beforeSpeedSample.set(forgeWorkDone(forge)))
                .thenExecuteAfter(10, () -> test.assertValueEqual(forgeWorkDone(forge) - beforeSpeedSample.get(), 165_000L,
                        "A master and blaze powder advance ten ticks at 165% of normal"))
                .thenWaitUntil(() -> test.assertValueEqual(master.professionExperience(level, metallurgy), 1501, "The replacement finishes the saved cycle"))
                .thenExecute(() -> {
                    test.assertValueEqual(forge.experience(), 1L, "The completed batch awards one facility XP");
                    test.assertTrue(forge.inventory().getItem(1).isEmpty() && forge.inventory().getItem(4).isEmpty(),
                            "The batch uses exactly one input and one blaze powder");
                    int coalBlocks = forge.inventory().getItem(0).getCount();
                    int heat = ((Number) forgeField(forge, "forgeHeat")).intValue();
                    int suppliedHeat = ForgeCatalog.fuelTicks(level, new ItemStack(Items.COAL_BLOCK));
                    int cost = ForgeCatalog.resolve(level, new ItemStack(Items.RAW_COPPER)).orElseThrow().cookingTicks();
                    test.assertTrue(coalBlocks == 1 && heat == 0 || coalBlocks == 0 && heat == suppliedHeat - cost,
                            "Mastery either preserves the block or burns it once without duplicating stored heat");
                    test.assertValueEqual(forge.goodsCount(), 1, "Output remains at the Forge when storage is full");
                })
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(forge.goodsCount(), 1, "Waiting for Warehouse space retains the output");
                    warehouse.inventory().clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(warehouse.inventory().countItem(Items.COPPER_INGOT), 1,
                        "Once there is room, the worker delivers the single batch"))
                .thenExecute(() -> {
                    standAt(test, player, MINE);
                    action(test, player, forge, MINE, "release", null);
                    test.assertTrue(master.hasMastery(level, metallurgy), "Releasing the worker preserves the earned trait");
                    level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    static void forgeWorkforce(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ForgeWorkforceOwner");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        placeAt(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        placeAt(test, player, MINE, new ItemStack(ColoniesContent.FORGE_ITEM.get()));
        var forge = facility(test, MINE);
        var worker = recruit(test, player, STATUE);
        standAt(test, player, MINE);
        action(test, player, forge, MINE, "assign", worker.getUUID());
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(forge)));
        forge.inventory().setItem(0, new ItemStack(Items.COAL_BLOCK));
        forge.inventory().setItem(1, new ItemStack(Items.RAW_COPPER));

        var data = ColoniesData.get(level);
        var workBeforeBlock = new java.util.concurrent.atomic.AtomicLong();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(forgeWorkDone(forge) > 0, "The metallurgist begins smelting"))
                .thenExecute(() -> {
                    workBeforeBlock.set(forgeWorkDone(forge));
                    standAt(test, player, HALL);
                    use(test, player, HALL, ItemStack.EMPTY);
                    var hallMenu = (DetailsMenu) player.containerMenu;
                    test.assertValueEqual(hallMenu.hallOptions().orElseThrow().workforce(), new TownHallOptions.Workforce(1, 0, 0),
                            "The metallurgist counts as working while smelting");
                    test.assertTrue(data.storeGoods(level, worker.getUUID(), forge, new ItemStack(Items.IRON_INGOT), 64),
                            "Fill the Forge Goods buffer while fuel and material remain");
                    test.assertTrue(forge.canSmelt(level) && forge.goodsBlocked(), "Supplies are present but there is no room for output");
                })
                .thenExecuteAfter(22, () -> {
                    var hallMenu = (DetailsMenu) player.containerMenu;
                    hallMenu.broadcastChanges();
                    test.assertValueEqual(hallMenu.hallOptions().orElseThrow().workforce(), new TownHallOptions.Workforce(0, 1, 0),
                            "The assigned metallurgist counts as idle while the buffer is full");
                    test.assertValueEqual(forgeWorkDone(forge), workBeforeBlock.get(), "A full Goods buffer pauses smelting");
                    standAt(test, player, MINE);
                    use(test, player, MINE, ItemStack.EMPTY);
                    var forgeMenu = (WorkplaceMenu) player.containerMenu;
                    forgeMenu.broadcastChanges();
                    test.assertTrue(forgeMenu.takeGoods(player, forgeMenu.goods().revision(), 0), "Make room in Goods again");
                })
                .thenWaitUntil(() -> test.assertTrue(forgeWorkDone(forge) > workBeforeBlock.get(), "Smelting resumes when space opens up"))
                .thenSucceed();
    }

    private static long forgeWorkDone(ColoniesData.Facility forge) {
        var progress = forgeField(forge, "forgeProgress");
        return progress == null ? 0 : ((Number) forgeField(progress, "completed")).longValue();
    }

    private static Object forgeField(Object object, String name) {
        try {
            var field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not inspect Forge test state", failure);
        }
    }

    private static void placeAt(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack stack) {
        standAt(test, player, pos);
        place(test, player, pos, stack);
    }

    static DetailsMenu hallChecks(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        standAt(test, player, pos);
        use(test, player, pos, ItemStack.EMPTY);
        var menu = (DetailsMenu) player.containerMenu;
        menu.broadcastChanges();
        return menu;
    }

    static void train(ServerLevel level, MiniatureGolem worker, Identifier profession, int skillLevel) {
        int threshold = ProfessionSkill.minimumExperience(skillLevel);
        for (int xp = worker.professionExperience(level, profession); xp < threshold; xp++) {
            worker.gainExperience(level, profession);
        }
    }

    static void upgradeWorkplace(GameTestHelper test, ServerPlayer player, BlockPos pos, MiniatureGolem worker,
                                 ColoniesData.Facility warehouse, int target) {
        standAt(test, player, pos);
        use(test, player, pos, ItemStack.EMPTY);
        var menu = (WorkplaceMenu) player.containerMenu;
        menu.broadcastChanges();
        var data = ColoniesData.get(test.getLevel());
        for (int level = menu.view().progress().level(); level < target; level++) {
            var progress = menu.view().progress();
            int remaining = progress.nextThreshold() - (int) progress.experience();
            MineGameTests.completeLoads(test, data, worker.getUUID(), warehouse, remaining);
            var kit = progress.level() == 1 ? CoreContent.WORKPLACE_UPGRADE_KIT_2.get() : CoreContent.WORKPLACE_UPGRADE_KIT_3.get();
            test.assertTrue(MineGameTests.useKit(test, player, pos, new ItemStack(kit)), "Apply the workplace upgrade");
            menu.broadcastChanges();
            test.assertValueEqual(menu.view().progress().level(), level + 1, "The workplace reached the next level");
            warehouse.inventory().clearContent();
        }
    }

    private static void assignHauler(GameTestHelper test, ServerPlayer player, BlockPos pos, MiniatureGolem hauler) {
        standAt(test, player, pos);
        use(test, player, pos, ItemStack.EMPTY);
        var menu = (WarehouseMenu) player.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.change(player, menu.view().revision(), 0, Optional.of(hauler.getUUID())), "Assign a Warehouse hauler");
    }

    private static void completeForgeMilestone(ServerLevel level, ColoniesData.Facility forge) {
        try {
            var data = ColoniesData.get(level);
            var supply = ColoniesData.class.getDeclaredMethod("markForgeHaulerSupply", ColoniesData.Facility.class);
            supply.setAccessible(true);
            supply.invoke(data, forge);
            finishForgeMilestone(level, data, forge);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not set up a supplied Forge", failure);
        }
    }

    static void finishForgeMilestone(ServerLevel level, ColoniesData data, ColoniesData.Facility forge) {
        try {
            var produced = ColoniesData.class.getDeclaredMethod("markForgeOutput", ServerLevel.class, ColoniesData.Facility.class);
            produced.setAccessible(true);
            produced.invoke(data, level, forge);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not finish the Forge test milestone", failure);
        }
    }

    private static void completeStability(ServerLevel level, TownHallData.Settlement settlement) {
        try {
            var observe = TownHallData.class.getDeclaredMethod("observeQualification", TownHallData.Settlement.class,
                    long.class, TownHallAdvancement.Qualification.class);
            observe.setAccessible(true);
            var data = TownHallData.get(level);
            long now = level.getGameTime();
            for (long tick = now - 72_000; tick <= now; tick += 20) {
                observe.invoke(data, settlement, tick, TownHallAdvancement.Qualification.MET);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not set up qualified stability", failure);
        }
    }

    private static void service(ServerPlayer player, MiniatureGolem worker, ItemStack item) {
        player.snapTo(worker.position().add(0, 0, -1));
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        worker.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
    }

    private static void assertSavedHistory(GameTestHelper test, MiniatureGolem worker, String field, int expected) {
        var server = test.getLevel().getServer();
        server.getDataStorage().saveAndJoin();
        try {
            var save = server.getWorldPath(LevelResource.ROOT).resolve("data/clockwork_core/golems.dat");
            var entry = NbtIo.readCompressed(save, NbtAccounter.create(8 * 1024 * 1024)).getListOrEmpty("data").stream()
                    .map(tag -> tag.asCompound().orElseThrow())
                    .filter(tag -> tag.read("id", UUIDUtil.CODEC).filter(worker.getUUID()::equals).isPresent())
                    .findFirst().orElseThrow();
            test.assertValueEqual(entry.getCompoundOrEmpty("milestones").getIntOr(field, -1), expected,
                    "Milestones are written under the golem's identity");
        } catch (IOException failure) {
            throw new IllegalStateException("Could not read saved golem milestones", failure);
        }
    }

    private static void teach(MiniatureGolem worker, ServerLevel level, Identifier skill, int target) {
        for (int xp = worker.professionExperience(level, skill); xp < target; xp++) {
            worker.gainExperience(level, skill);
        }
    }

    private static void useUpgrade(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack kit,
                                   boolean succeeds, ServerPlayer... recipients) {
        var channels = java.util.Arrays.stream(recipients)
                .map(recipient -> (EmbeddedChannel) recipient.connection.getConnection().channel()).toList();
        var before = channels.stream().map(channel -> channel.flushOutbound().outboundMessages().size()).toList();
        var target = test.absolutePos(pos);
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        var result = player.gameMode.useItemOn(player, test.getLevel(), kit, InteractionHand.MAIN_HAND,
                new BlockHitResult(target.getCenter(), Direction.UP, target, false));
        if (succeeds) test.assertTrue(result.consumesAction(), "An upgrade succeeds at " + pos);
        for (int i = 0; i < channels.size(); i++) {
            var packets = channels.get(i).flushOutbound().outboundMessages().stream().skip(before.get(i)).toList();
            var sounds = packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                    .map(ClientboundSoundPacket.class::cast)
                    .filter(packet -> packet.getSound().value().equals(SoundEvents.AXE_WAX_OFF)).toList();
            var particles = packets.stream().filter(ClientboundLevelParticlesPacket.class::isInstance)
                    .map(ClientboundLevelParticlesPacket.class::cast)
                    .filter(packet -> packet.getParticle() == ParticleTypes.WAX_OFF).toList();
            test.assertValueEqual(sounds.size(), succeeds ? 1 : 0, "One axe wax-off sound per successful upgrade");
            if (!succeeds) {
                test.assertTrue(particles.isEmpty(), "Rejected upgrades send no wax-off particles");
                continue;
            }
            test.assertTrue(particles.size() >= 15 && particles.size() <= 25, "One wax-off burst across five faces");
            var location = test.absolutePos(pos);
            var state = test.getBlockState(pos);
            var outline = ((MiniatureOutline) state.getBlock()).buildingOutline(state, test.getLevel(), location);
            var bounds = outline.shape().bounds().move(outline.origin());
            test.assertTrue(particles.stream().anyMatch(particle -> particle.getX() < bounds.minX)
                    && particles.stream().anyMatch(particle -> particle.getX() > bounds.maxX)
                    && particles.stream().anyMatch(particle -> particle.getZ() < bounds.minZ)
                    && particles.stream().anyMatch(particle -> particle.getZ() > bounds.maxZ)
                    && particles.stream().anyMatch(particle -> particle.getY() > bounds.maxY),
                    "Wax-off particles surround the upgraded building");
        }
    }

    private static void standAt(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(pos.north())));
    }

    static ServerPlayer connectPlayer(ServerLevel level, String name) {
        var player = login(level, name);
        if (Boolean.getBoolean("clockwork.partyAwards")) PartyAwardChecks.watch(player);
        return player;
    }

    static ServerPlayer login(ServerLevel level, String name) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        // Headless players have no configuration login exchange.
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {};
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        return player;
    }

    static AdvancementProgress progress(ServerPlayer player, String id) {
        var advancement = player.level().getServer().getAdvancements().get(ClockworkColonies.id(id));
        var progress = player.getAdvancements().getOrStartProgress(advancement);
        if (Boolean.getBoolean("clockwork.partyAwards") && progress.isDone() && !id.equals("root")) {
            PartyAwardChecks.verify(player, id);
        }
        return progress;
    }
}
