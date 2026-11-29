package net.sprocketgames.clockwork.test;

import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ClockworkGameTests.MOD_ID)
public final class ClockworkGameTests {
    public static final String MOD_ID = "clockwork_tests";
    private static final Identifier LEVEL_ONE_TOWN_HALL = Identifier.fromNamespaceAndPath("clockwork_core", "town_hall/level_1");
    private static final Identifier LEVEL_ONE_WAREHOUSE = Identifier.fromNamespaceAndPath("clockwork_colonies", "warehouse/level_1");

    private final DeferredRegister<Consumer<GameTestHelper>> functions = DeferredRegister.create(Registries.TEST_FUNCTION, MOD_ID);
    private final Map<ResourceKey<Consumer<GameTestHelper>>, Fixture> tests = new LinkedHashMap<>();

    public ClockworkGameTests(IEventBus modBus) {
        var tradeItems = DeferredRegister.createItems(MOD_ID);
        tradeItems.registerSimpleItem("trade_goods");
        tradeItems.register(modBus);
        addTest("shared_upgrade_recipes", SharedRecipeTests::crafting);
        addTest("guide_tips", GuideGameTests::tips);
        var press = new Fixture(id("empty"), 0, 95);
        addTest("shrinking_machine_statue", ShrinkingMachineTests::statueCycle, press);
        var bareStatues = new Block[] { Blocks.COPPER_GOLEM_STATUE, Blocks.EXPOSED_COPPER_GOLEM_STATUE,
                Blocks.WEATHERED_COPPER_GOLEM_STATUE, Blocks.OXIDIZED_COPPER_GOLEM_STATUE };
        var waxedStatues = new Block[] { Blocks.WAXED_COPPER_GOLEM_STATUE, Blocks.WAXED_EXPOSED_COPPER_GOLEM_STATUE,
                Blocks.WAXED_WEATHERED_COPPER_GOLEM_STATUE, Blocks.WAXED_OXIDIZED_COPPER_GOLEM_STATUE };
        for (var stage : WeatherState.values()) {
            addTest("shrinking_machine_" + stage.getSerializedName(),
                    test -> ShrinkingMachineTests.statueVariant(test, bareStatues[stage.ordinal()], stage, false), press);
            addTest("shrinking_machine_waxed_" + stage.getSerializedName(),
                    test -> ShrinkingMachineTests.statueVariant(test, waxedStatues[stage.ordinal()], stage, true), press);
        }
        addTest("shrinking_machine_cage_resume", ShrinkingMachineTests::cageResume, press);
        addTest("shrinking_machine_break_refund", ShrinkingMachineTests::breakRefund, press);
        addTest("shrinking_machine_skylight", ShrinkingMachineTests::skylight, new Fixture(id("empty"), 40, 220));
        if (!net.neoforged.fml.ModList.get().isLoaded("clockwork_colonies")) {
            functions.register(modBus);
            modBus.addListener(this::registerTests);
            return;
        }
        if (Boolean.getBoolean("clockwork.boostBoundary")) {
            addTest("mine_reserve_boundary", BatchDeliveryGameTests::reserveBoundary, new Fixture(id("workplace"), 65, 350));
            addTest("trade_datapack_reload", test -> test.runAfterDelay(360, () -> TradeGameTests.reload(test)),
                    new Fixture(id("workplace"), 65, 1200));
            functions.register(modBus);
            modBus.addListener(this::registerTests);
            return;
        }
        if (Boolean.getBoolean("clockwork.compactTerritory")) {
            addTest("compact_colony_territory", ColonyAdvancementGameTests::compactTerritory, new Fixture(id("workplace"), 65, 2400));
            addTest("trade_expansion", TradeGameTests::expansion, new Fixture(id("workplace"), 65, 24000));
            functions.register(modBus);
            modBus.addListener(this::registerTests);
            return;
        }
        if (Boolean.getBoolean("clockwork.partyAwards")) {
            addTest("party_service_credit", ColonyAdvancementGameTests::partyService, new Fixture(id("workplace"), 65, 3000));
            addTest("party_credit_catalogue", PartyAwardChecks::verifyCatalogue, new Fixture(id("empty"), 0, 4100));
        }
        if (Boolean.getBoolean("clockwork.colonyAcceptance")) {
            addTest("trade_team_access", TradeGameTests::teamAccess, new Fixture(id("workplace"), 65, 400));
            for (int i = 0; i < 3; i++) {
                int colony = i;
                addTest("loaded_colony_" + i, test -> ColonyAcceptanceTests.run(test, colony),
                        new Fixture(id("workplace"), 72, 3600));
            }
            functions.register(modBus);
            modBus.addListener(this::registerTests);
            return;
        }
        addTest("block_stages_and_bottles", OxidationGameTests::blockStagesAndBottles);
        addTest("wax_axe_and_ineligible_targets", OxidationGameTests::waxAxeAndIneligibleTargets);
        addTest("door_and_double_chest", OxidationGameTests::doorAndDoubleChest);
        addTest("statue_data", OxidationGameTests::statueData);
        addTest("golem_stages_and_wax", OxidationGameTests::golemStagesAndWax);
        addTest("same_tick_players", OxidationGameTests::sameTickPlayers);
        addTest("protected_interactions", OxidationGameTests::protectedInteractions);
        addTest("oxidation_splash", OxidationGameTests::oxidationSplash);
        var recruitment = new Fixture(id("recruitment"), 64);
        addTest("town_hall_footprint", RecruitmentGameTests::townHallFootprint, recruitment);
        addTest("golem_recruitment", RecruitmentGameTests::golemRecruitment, recruitment);
        addTest("creative_statue_pick", RecruitmentGameTests::creativeStatuePick, recruitment);
        addTest("creative_statue_reuse", RecruitmentGameTests::creativeStatueReuse, recruitment);
        addTest("waiting_and_unregistered", RecruitmentGameTests::waitingAndUnregistered, recruitment);
        addTest("town_hall_level_one", ClockworkGameTests::townHallLevelOne, new Fixture(LEVEL_ONE_TOWN_HALL, 0));
        addTest("warehouse_level_one", ClockworkGameTests::warehouseLevelOne, new Fixture(LEVEL_ONE_WAREHOUSE, 0));
        addTest("trade_exports", TradeGameTests::exports, new Fixture(id("workplace"), 65, 3200));
        addTest("trade_priority_and_return", TradeGameTests::priorityAndReturn, new Fixture(id("workplace"), 65, 2200));
        addTest("workplace_delivery", WorkplaceGameTests::delivery, new Fixture(id("workplace"), 65, 3600));
        addTest("workplace_menus", WorkplaceGameTests::menus, new Fixture(id("workplace"), 65));
        addTest("workplace_menu_territory", WorkplaceGameTests::workplaceMenuTerritory, new Fixture(id("workplace"), 65));
        addTest("golem_cargo_inventory", CargoMenuGameTests::inventory, new Fixture(id("workplace"), 65));
        addTest("golem_cargo_manual_delivery", CargoMenuGameTests::manualDelivery, new Fixture(id("workplace"), 65, 1600));
        addTest("golem_cargo_in_transit", CargoMenuGameTests::editDuringDelivery, new Fixture(id("workplace"), 65, 800));
        addTest("golem_cargo_hauler", CargoMenuGameTests::hauler, new Fixture(id("workplace"), 65, 550));
        var transport = new Fixture(id("workplace"), 65);
        addTest("tongs_transport", TransportTests::transport, transport);
        addTest("town_hall_roster", TransportTests::townHallRoster, transport);
        addTest("admin_diagnostics", TransportTests::adminDiagnostics, new Fixture(id("workplace"), 65, 750));
        addTest("tongs_return_around_town_hall", TransportTests::returnAroundTownHall, new Fixture(id("workplace"), 65, 1200));
        addTest("forge_route_around_animal_pen", WorkplaceGameTests::forgeRouteAroundAnimalPen, new Fixture(id("workplace"), 65, 1500));
        addTest("freeze_on_hall_removal", TransportTests::freeze, transport);
        addTest("freeze_inside_workplace", TransportTests::freezeInsideWorkplace, transport);
        addTest("freeze_after_unload", TransportTests::unloaded, transport);
        addTest("overlapping_frozen_workers", TransportTests::occupied, transport);
        addTest("undermined_settlement_salvage", TransportTests::salvage, transport);
        addTest("whole_footprint_support", TransportTests::support, transport);
        addTest("workplace_roster", WorkplaceGameTests::workerRoster, new Fixture(id("workplace"), 65));
        addTest("mine_tnt", WorkplaceGameTests::mineTnt, new Fixture(id("workplace"), 65, 550));
        addTest("quarry_tnt", WorkplaceGameTests::quarryTnt, new Fixture(id("workplace"), 65, 550));
        addTest("mine_equipment", MineGameTests::equipment, new Fixture(id("workplace"), 65));
        addTest("mine_focused_delivery", MineGameTests::focusedDelivery, new Fixture(id("workplace"), 65, 800));
        addTest("mixed_dual_input", ProducerProgressionGameTests::mixedPlanting, new Fixture(id("workplace"), 65, 850));
        addTest("grower_weight_intervals", BalanceTests::weights);
        for (boolean master : new boolean[] {false, true}) {
            for (boolean boosted : new boolean[] {false, true}) {
                addTest("farm_round_" + master + "_" + boosted, test -> BalanceTests.round(test, master, boosted),
                        new Fixture(id("workplace"), 65, 850));
            }
        }
        addTest("mine_crafting", MineGameTests::crafting);
        addTest("grower_delivery", WorkplaceGameTests::growers, new Fixture(id("workplace"), 65, 1200));
        addTest("grower_display_batches", WorkplaceGameTests::growerDisplayBatches, new Fixture(id("workplace"), 65, 5600));
        addTest("grower_focus", WorkplaceGameTests::growerFocus, new Fixture(id("workplace"), 65, 9500));
        addTest("farm_footprint", WorkplaceGameTests::farmFootprint, new Fixture(id("workplace"), 65));
        addTest("compact_facility_footprints", WorkplaceGameTests::compactFootprints, new Fixture(id("workplace"), 65));
        addTest("miniature_break_skylight", WorkplaceGameTests::miniatureBreakSkylight, new Fixture(id("workplace"), 65, 200));
        addTest("miniature_centered_placement", PlacementGameTests::centeredPlacement, new Fixture(id("workplace"), 65, 100));
        addTest("miniature_collision", WorkplaceGameTests::miniatureCollision, new Fixture(id("workplace"), 65, 1200));
        addTest("visible_workplace_activity", WorkplaceGameTests::visibleActivity, new Fixture(id("workplace"), 65, 1800));
        addTest("warehouse_aisles", WorkplaceGameTests::warehouseAisles, new Fixture(id("workplace"), 65, 1800));
        addTest("warehouse_perched_carrier", WorkplaceGameTests::warehousePerchedCarrier, new Fixture(id("workplace"), 65, 1800));
        addTest("warehouse_rear_exit", WorkplaceGameTests::warehouseRearExit, new Fixture(id("workplace"), 65, 1800));
        addTest("workplace_goods", WorkplaceGameTests::workplaceGoods, new Fixture(id("workplace"), 65, 6800));
        addTest("goods_player_collects_first", test -> PhaseFiveGameTests.concurrentGoods(test, true), new Fixture(id("workplace"), 65));
        addTest("goods_hauler_collects_first", test -> PhaseFiveGameTests.concurrentGoods(test, false), new Fixture(id("workplace"), 65));
        addTest("golem_travel_scale", WorkplaceGameTests::golemTravelScale, new Fixture(id("workplace"), 65, 80));
        addTest("blocked_worker_routes", WorkplaceGameTests::blockedWorkerRoutes, new Fixture(id("workplace"), 65, 1100));
        addTest("golem_grass_wear", TrailGameTests::grassWear, new Fixture(id("workplace"), 65, 950));
        addTest("golem_farm_wear", TrailGameTests::farmWear, new Fixture(id("workplace"), 65, 950));
        addTest("grass_wear_recovery", TrailGameTests::grassRecovery, new Fixture(id("workplace"), 65, 1280));
        addTest("usable_territory_fence", TrailGameTests::fenceRemoval, new Fixture(id("workplace"), 65));
        addTest("quarry_delivery", WorkplaceGameTests::quarry, new Fixture(id("workplace"), 65, 3300));
        addTest("configured_quarry", ProducerProgressionGameTests::configuredQuarry, new Fixture(id("workplace"), 65, 500));
        addTest("workplace_focus_budget", ProducerProgressionGameTests::focusBudget, new Fixture(id("workplace"), 65, 3400));
        addTest("workplace_dual_planting", ProducerProgressionGameTests::dualPlanting, new Fixture(id("workplace"), 65, 4600));
        addTest("lumberyard_vanilla_saplings", ProducerProgressionGameTests::vanillaSaplings, new Fixture(id("workplace"), 65));
        addTest("farm_vanilla_crops", ProducerProgressionGameTests::vanillaCrops, new Fixture(id("workplace"), 65));
        addTest("configured_plantings", ProducerProgressionGameTests::configuredPlantings, new Fixture(id("workplace"), 65, 1000));
        addTest("batch_threshold_partial_deposit", BatchDeliveryGameTests::thresholdAndPartialDeposit, new Fixture(id("workplace"), 65, 2100));
        addTest("batch_capacity_mixed_save", BatchDeliveryGameTests::capacityAndMixedSave, new Fixture(id("workplace"), 65, 900));
        addTest("batch_worker_unload", BatchDeliveryGameTests::workerUnload, new Fixture(id("workplace"), 65, 550));
        addTest("master_mining_wear", test -> BatchDeliveryGameTests.masterMiningWear(test, false), new Fixture(id("workplace"), 65, 1400));
        addTest("boosted_master_mining_wear", test -> BatchDeliveryGameTests.masterMiningWear(test, true), new Fixture(id("workplace"), 65, 1400));
        addTest("warehouse_progression", PhaseFiveGameTests::warehouseProgression, new Fixture(id("workplace"), 65));
        addTest("hauling_and_release", PhaseFiveGameTests::haulingAndRelease, new Fixture(id("workplace"), 65, 700));
        addTest("concurrent_partial_pickup", test -> {
            try {
                PhaseFiveGameTests.concurrentPartialPickup(test);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not exercise shared pickup capacity", failure);
            }
        }, new Fixture(id("workplace"), 65, 600));
        addTest("skilled_hauler_capacity", PhaseFiveGameTests::skilledHaulerCapacity, new Fixture(id("workplace"), 65, 2400));
        addTest("repair_station", PhaseFiveGameTests::repairs, new Fixture(id("workplace"), 65, 5000));
        addTest("repair_station_levels", PhaseFiveGameTests::repairStationLevels, new Fixture(id("workplace"), 65, 20000));
        addTest("repair_station_queue", PhaseFiveGameTests::repairQueue, new Fixture(id("workplace"), 65, 1800));
        addTest("maintenance_clocks", PhaseFiveGameTests::maintenanceClocks, new Fixture(id("workplace"), 65, 300));
        addTest("golem_renaming", PhaseFiveGameTests::golemRenaming, new Fixture(id("workplace"), 65, 200));
        addTest("golem_skill_progression", GolemSkillGameTests::progression, new Fixture(id("workplace"), 65, 300));
        addTest("golem_trait_cargo", GolemSkillGameTests::reinforcedCargo, new Fixture(id("workplace"), 65, 260));
        addTest("reinforced_hauler_capacity", PhaseFiveGameTests::reinforcedHaulerCapacity, new Fixture(id("workplace"), 65, 2400));
        addTest("golem_trait_migration", GolemSkillGameTests::migration, new Fixture(id("workplace"), 65, 200));
        addTest("golem_master_work_rates", GolemSkillGameTests::masterWorkRates, new Fixture(id("workplace"), 65, 400));
        addTest("workplace_renaming", PhaseFiveGameTests::workplaceRenaming, new Fixture(id("workplace"), 65, 200));
        addTest("early_colony_advancements", ColonyAdvancementGameTests::earlyColony, new Fixture(id("workplace"), 65, 650));
        addTest("profession_advancements", ColonyAdvancementGameTests::professionMilestones, new Fixture(id("workplace"), 65, 1800));
        addTest("maintenance_advancements", ColonyAdvancementGameTests::maintenanceAndRoster, new Fixture(id("workplace"), 65));
        addTest("hidden_spinning_advancement", ColonyAdvancementGameTests::spinningGolems, new Fixture(id("workplace"), 65));
        addTest("animal_capture_and_decoration", HusbandryGameTests::captureAndDecorate, new Fixture(id("workplace"), 65, 95));
        addTest("configured_animal", HusbandryGameTests::configuredAnimal, new Fixture(id("workplace"), 65));
        addTest("husbandry_tiers_and_focus", HusbandryGameTests::tiersAndFocus, new Fixture(id("workplace"), 65));
        addTest("husbandry_production_and_delivery", HusbandryGameTests::productionAndDelivery, new Fixture(id("workplace"), 65, 3200));
        addTest("frozen_golem_vanilla_poses", HusbandryGameTests::frozenPose, new Fixture(id("workplace"), 65));
        addTest("settlement_advancements", ColonyAdvancementGameTests::settlementMilestones, new Fixture(id("workplace"), 65, 900));
        addTest("forge_workshop", ColonyAdvancementGameTests::forgeWorkshop, new Fixture(id("workplace"), 65, 3800));
        addTest("forge_interruption", ColonyAdvancementGameTests::forgeInterruption, new Fixture(id("workplace"), 65, 1000));
        addTest("forge_workforce", ColonyAdvancementGameTests::forgeWorkforce, new Fixture(id("workplace"), 65, 350));
        addTest("forge_self_supply", ForgeSupplyGameTests::selfSupply, new Fixture(id("workplace"), 65, 2600));
        addTest("forge_metallurgist_keeps_smelting", ForgeSupplyGameTests::metallurgistKeepsSmelting, new Fixture(id("workplace"), 65, 1100));
        addTest("workplace_hauler_tool_and_boost", ForgeSupplyGameTests::haulerToolAndBoost, new Fixture(id("workplace"), 65, 1300));
        addTest("workplace_self_replacement_tool", ForgeSupplyGameTests::selfReplacementTool, new Fixture(id("workplace"), 65, 1300));
        addTest("workplace_self_repair_supplies", ForgeSupplyGameTests::selfRepairSupplies, new Fixture(id("workplace"), 65, 1800));
        addTest("admin_building_levels", ForgeSupplyGameTests::adminBuildingLevels, new Fixture(id("workplace"), 65, 120));
        addTest("forge_hauler_supply", ForgeSupplyGameTests::haulerSupply, new Fixture(id("workplace"), 65, 2000));
        addTest("forge_goods_from_both", ForgeSupplyGameTests::collectGoodsFromBothForges, new Fixture(id("workplace"), 65, 1800));
        addTest("forge_simultaneous_handoffs", ForgeSupplyGameTests::simultaneousForgeHandoffs, new Fixture(id("workplace"), 65, 1200));
        addTest("forge_pickup_with_supplies", ForgeSupplyGameTests::pickupWithSupplies, new Fixture(id("workplace"), 65, 2000));
        addTest("forge_supply_focus", ForgeSupplyGameTests::supplyFocus, new Fixture(id("workplace"), 65, 1200));
        addTest("forge_supply_multiple_focuses", ForgeSupplyGameTests::multipleSupplyFocuses, new Fixture(id("workplace"), 65, 2000));
        addTest("forge_restock_threshold", ForgeSupplyGameTests::restockThreshold, new Fixture(id("workplace"), 65, 1200));
        addTest("forge_after_broken_farmer", ForgeSupplyGameTests::brokenFarmerHandoff, new Fixture(id("workplace"), 65, 1800));
        addTest("forge_blocked_cold_restock", ForgeSupplyGameTests::blockedColdForge, new Fixture(id("workplace"), 65, 900));
        addTest("town_hall_stability", PhaseFiveGameTests::townHallStability, new Fixture(id("workplace"), 65, 200));
        functions.register(modBus);
        addTest("discovery_rewards", DiscoveryGameTests::rewards);
        addTest("discovery_recruit", RecruitmentGameTests::discoveryRecruit, new Fixture(id("recruitment"), 64));

        addTest("discovery_surfaces_and_ruins", DiscoveryGameTests::surfacesAndRuins);
        for (var type : java.util.List.of("abandoned_outpost", "abandoned_settlement", "active_outpost", "active_settlement")) {
            addTest("discovery_" + type, test -> DiscoveryGameTests.checkSite(test, type), new Fixture(id("discovery_terrain"), 0, 1600));
        }
        modBus.addListener(this::registerTests);
    }

    private void addTest(String name, Consumer<GameTestHelper> test) {
        addTest(name, test, new Fixture(id("empty"), 0));
    }

    private void addTest(String name, Consumer<GameTestHelper> test, Fixture fixture) {
        if (Boolean.getBoolean("clockwork.partyAwards") && !PartyAwardChecks.SCENARIOS.contains(name)) return;
        var function = functions.register(name, () -> test);
        tests.put(function.getKey(), fixture);
    }

    private void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("core"));
        tests.forEach((function, fixture) -> {
            var data = new TestData<>(environment, fixture.structure, fixture.maxTicks, 0, true,
                    Rotation.NONE, false, 1, 1, false, fixture.padding);
            event.registerTest(function.identifier(), new FunctionGameTestInstance(function, data));
        });
    }

    private static void townHallLevelOne(GameTestHelper test) {
        var template = test.getLevel().getStructureManager().get(LEVEL_ONE_TOWN_HALL).orElseThrow();
        test.assertValueEqual(template.getSize(), new Vec3i(9, 7, 9), "Pavilion source dimensions");

        var bell = new BlockPos(4, 4, 4);
        test.assertBlockPresent(Blocks.BELL, bell);
        test.assertBlockProperty(bell, BellBlock.ATTACHMENT, BellAttachType.CEILING);
        test.assertBlockProperty(bell, BellBlock.FACING, Direction.SOUTH);
        test.assertBlockPresent(Blocks.COPPER_CHAIN.waxedExposed(), bell.above());

        var settings = new StructurePlaceSettings();
        test.assertValueEqual(template.filterBlocks(BlockPos.ZERO, settings, Blocks.POLISHED_TUFF).size(), 62, "Tuff floor");
        test.assertValueEqual(template.filterBlocks(BlockPos.ZERO, settings, Blocks.COPPER_LANTERN.waxedExposed()).size(), 4,
                "Four pavilion lanterns");
        test.assertTrue(template.filterBlocks(BlockPos.ZERO, settings, Blocks.GRASS_BLOCK).isEmpty(),
                "Town Hall flooring leaves the natural terrain visible in the gaps");
        test.succeed();
    }

    private static void warehouseLevelOne(GameTestHelper test) {
        var template = test.getLevel().getStructureManager().get(LEVEL_ONE_WAREHOUSE).orElseThrow();
        var size = template.getSize();
        test.assertValueEqual(size, new Vec3i(14, 7, 13), "Warehouse source dimensions");
        var layout = new CenteredMiniature(size.getX(), size.getZ());
        for (Rotation rotation : Rotation.values()) {
            test.assertValueEqual(layout.position(7, 1, 6.5, rotation),
                    new Vec3(1, 1.0 / 256, 1), "The centered Warehouse floor meets the terrain");
        }

        var settings = new StructurePlaceSettings();
        test.assertValueEqual(template.filterBlocks(BlockPos.ZERO, settings, Blocks.POLISHED_TUFF).size(), 182, "Tuff floor blocks");
        int chestCount = 0;
        for (var row : new Block[] {Blocks.WAXED_EXPOSED_COPPER_CHEST, Blocks.WAXED_WEATHERED_COPPER_CHEST}) {
            var chests = template.filterBlocks(BlockPos.ZERO, settings, row);
            chestCount += chests.size();
            for (var chest : chests) {
                test.assertBlockPresent(row, chest.pos());
                test.assertContainerEmpty(chest.pos());
            }
        }
        test.assertValueEqual(chestCount, 80, "Waxed copper chest blocks");

        var lantern = new BlockPos(8, 5, 2);
        test.assertBlockPresent(Blocks.COPPER_LANTERN.waxedExposed(), lantern);
        test.assertBlockProperty(lantern, BlockStateProperties.HANGING, true);
        test.succeed();
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private record Fixture(Identifier structure, int padding, int maxTicks) {
        Fixture(Identifier structure, int padding) {
            this(structure, padding, 40);
        }
    }
}
