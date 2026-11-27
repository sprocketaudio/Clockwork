package net.sprocketgames.clockwork.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.sprocketgames.clockwork.colonies.*;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import net.sprocketgames.clockwork.core.building.MiniatureRuin;
import net.sprocketgames.clockwork.core.golem.*;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallPlot;

final class DiscoveryGameTests {
    static void rewards(GameTestHelper test) {
        var expectedRates = java.util.Map.of("abandoned_outpost", 32, "abandoned_settlement", 64,
                "active_outpost", 128, "active_settlement", 512);
        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        expectedRates.forEach((type, chance) -> {
            var feature = registry.getValueOrThrow(ResourceKey.create(Registries.PLACED_FEATURE, ClockworkColonies.id(type)));
            var rarity = feature.placement().stream().filter(net.minecraft.world.level.levelgen.placement.RarityFilter.class::isInstance)
                    .map(net.minecraft.world.level.levelgen.placement.RarityFilter.class::cast).findFirst().orElseThrow();
            var json = net.minecraft.world.level.levelgen.placement.RarityFilter.CODEC.codec()
                    .encodeStart(com.mojang.serialization.JsonOps.INSTANCE, rarity).getOrThrow();
            test.assertValueEqual(json.getAsJsonObject().get("chance").getAsInt(), chance.intValue(), "Attempt rate for " + type);
        });
        var random = RandomSource.create(162);
        int[] levels = new int[5];
        int secondary = 0;
        int paired = 0;
        var related = java.util.Set.of(java.util.Set.of("mine", "quarry"), java.util.Set.of("mine", "forge"),
                java.util.Set.of("farm", "husbandry"), java.util.Set.of("lumberyard", "hauling"));
        for (int i = 0; i < 20000; i++) {
            var skills = DiscoveryRewards.DEFAULT.roll(random, java.util.Optional.empty(), java.util.Optional.empty());
            int highest = 0;
            for (int xp : skills.values()) {
                test.assertTrue(xp >= 0 && xp <= 1500, "Reward within skill thresholds");
                highest = Math.max(highest, ProfessionSkill.level(xp));
            }
            levels[highest - 1]++;
            test.assertTrue(skills.size() == 1 || skills.size() == 2, "One or two distinct professions");
            if (skills.size() == 2) {
                secondary++;
                int lower = skills.values().stream().mapToInt(ProfessionSkill::level).min().orElseThrow();
                test.assertTrue(lower >= Math.min(highest, 2) && lower <= Math.min(highest, 3), "Secondary level capped");
                if (related.contains(skills.keySet().stream().map(id -> id.getPath()).collect(java.util.stream.Collectors.toSet()))) paired++;
            }
        }
        // The uniform 30 percent branch can also select one of the eight directed related pairs.
        double expectedRelated = 0.70 + 0.30 * 8 / 42;
        test.assertTrue(Math.abs(paired / (double)secondary - expectedRelated) < 0.025, "70/30 pairing mix: " + paired);
        int[] expected = {3000, 6000, 6000, 4000, 1000};
        for (int i = 0; i < levels.length; i++) {
            test.assertTrue(Math.abs(expected[i] - levels[i]) < 200, "Level weight " + (i + 1));
        }
        test.assertTrue(Math.abs(secondary - 5000) < 200, "Second profession chance");
        com.mojang.logging.LogUtils.getLogger().info("Discovery reward sample: levels {}, secondary {}", java.util.Arrays.toString(levels), secondary);
        test.succeed();
    }

    static void surfacesAndRuins(GameTestHelper test) {
        test.assertValueEqual(net.sprocketgames.clockwork.core.trail.TrailSurface.material(Blocks.STONE.defaultBlockState()), Blocks.GRAVEL, "Gravel on stone");
        test.assertValueEqual(net.sprocketgames.clockwork.core.trail.TrailSurface.material(Blocks.SAND.defaultBlockState()), Blocks.RED_SAND, "Red sand on yellow sand");
        test.assertValueEqual(net.sprocketgames.clockwork.core.trail.TrailSurface.material(Blocks.RED_SAND.defaultBlockState()), Blocks.SAND, "Yellow sand on red sand");
        var snow = Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 3);
        test.assertValueEqual(net.sprocketgames.clockwork.core.trail.TrailSurface.snowHeight(snow), 0.375F, "Three visible snow layers");
        var ruin = net.sprocketgames.clockwork.colonies.GrowthGeometry.ruinedFarm().blocks();
        var bare = net.sprocketgames.clockwork.core.building.MiniatureRuin.damaged(FacilityKind.FARM.structure().blocks());
        int surviving = 0;
        int lost = 0;
        for (var spot : GrowthGeometry.plantingSpots(FacilityKind.FARM)) {
            var soil = bare.get(spot.below());
            boolean supported = soil != null && soil.is(Blocks.FARMLAND) && !bare.containsKey(spot);
            var plant = ruin.get(spot);
            test.assertTrue((plant != null && plant.is(Blocks.WHEAT)) == supported, "Wheat matches surviving farmland at " + spot);
            if (supported) surviving++;
            else lost++;
        }
        test.assertTrue(surviving > 0 && lost > 0, "Abandoned Farm has both planted beds and bare gaps");
        var models = new java.util.LinkedHashMap<String, java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState>>();
        for (var kind : FacilityKind.values()) models.put(kind.name(), kind.structure().blocks());
        for (var stage : TownHallPlot.Stage.values()) {
            var source = stage.structure().blocks();
            var ruinedHall = stage.ruinedStructure().blocks();
            models.put("Town Hall " + stage.level, source);
            checkHallGeometry(test, stage);
            int weathered = 0;
            for (var entry : ruinedHall.entrySet()) {
                var original = source.get(entry.getKey());
                var replacement = entry.getValue();
                if (replacement == original || replacement.is(Blocks.COBWEB)) continue;
                var copper = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(replacement.getBlock()).getPath();
                test.assertTrue(copper.startsWith("waxed_weathered_") || copper.startsWith("weathered_"),
                        "Intact copper details on the abandoned Town Hall weather");
                test.assertValueEqual(replacement.getBlock().withPropertiesOf(original), replacement,
                        "Weathering preserves the captured block properties");
                weathered++;
            }
            test.assertTrue(weathered > 0, "Level " + stage.level + " Town Hall has weathered copper in the ruin");
        }
        models.forEach((name, source) -> {
            var variant = net.sprocketgames.clockwork.core.building.MiniatureRuin.damaged(source);
            var changed = source.keySet().stream().filter(p -> source.get(p) != variant.get(p)).toList();
            long webs = variant.values().stream().filter(s -> s.is(Blocks.COBWEB)).count();
            test.assertTrue(webs >= 3 && source.size() - variant.size() >= 5, "Visible breaks and multiple webs on " + name);
            for (var p : changed) {
                test.assertTrue(java.util.Arrays.stream(net.minecraft.core.Direction.values())
                        .anyMatch(side -> changed.contains(p.relative(side))), "Connected break on " + name + " at " + p);
            }
            test.assertValueEqual(variant, net.sprocketgames.clockwork.core.building.MiniatureRuin.damaged(source),
                    "Ruin stable when rebaked: " + name);
        });
        test.succeed();
    }

    private static void checkHallGeometry(GameTestHelper test, TownHallPlot.Stage stage) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var hall = CoreContent.TOWN_HALL.get();
        var compact = hall.defaultBlockState().setValue(TownHallBlock.COMPACT, true);
        if (stage == TownHallPlot.Stage.BELL) {
            var bell = new BlockPos(4, 4, 4);
            test.assertTrue(stage.structure().blocks().get(bell).is(Blocks.BELL), "Pavilion bell hangs at its centre");
            test.assertTrue(stage.ruinedStructure().blocks().containsKey(bell.above()), "The ruined pavilion retains the bell support");
        }
        var layout = stage.layout(true);
        for (var facing : Direction.Plane.HORIZONTAL) {
            var state = TownHallBlock.forStage(compact.setValue(TownHallBlock.FACING, facing), stage);
            var rotation = TownHallBlock.rotation(state);
            boolean removedCollision = false;
            for (var pos : TownHallBlock.tiles(origin, state)) {
                int x = pos.getX() - origin.getX();
                int z = pos.getZ() - origin.getZ();
                var part = state.setValue(TownHallBlock.TILE_X, x).setValue(TownHallBlock.TILE_Z, z);
                var ruinedPart = part.setValue(MiniatureRuin.RUINED, true);
                var intact = part.getCollisionShape(level, pos);
                var ruined = ruinedPart.getCollisionShape(level, pos);
                removedCollision |= Shapes.joinIsNotEmpty(intact, ruined, BooleanOp.ONLY_FIRST);
                test.assertFalse(Shapes.joinIsNotEmpty(ruined, stage.ruinedStructure().tile(layout, rotation, x, z).collision(),
                        BooleanOp.NOT_SAME), "Collision follows the ruined Town Hall model");
                var outline = hall.buildingOutline(ruinedPart, level, pos).shape();
                test.assertFalse(Shapes.joinIsNotEmpty(outline, stage.ruinedStructure().outline(layout, rotation),
                        BooleanOp.NOT_SAME), "Whole-building outline follows the ruined Town Hall model");
            }
            test.assertTrue(removedCollision, "Removed Town Hall pieces clear space for " + stage + " facing " + facing);
        }
    }

    static void checkSite(GameTestHelper test, String type) {
        var level = test.getLevel();
        var corner = test.absolutePos(new BlockPos(16, 3, 16));
        var chunk = new ChunkPos(corner.getX() >> 4, corner.getZ() >> 4);
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,corner.getX(),corner.getZ());
        var base = new BlockPos(chunk.getMinBlockX(), Math.max(top + 1, corner.getY()), chunk.getMinBlockZ());
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
                .getValueOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, ClockworkColonies.id(type)));
        var config = (DiscoveryConfig)feature.config();
        var generator = level.getChunkSource().getGenerator();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            level.setBlockAndUpdate(base.offset(x, 0, z), Blocks.WATER.defaultBlockState());
        }
        test.assertTrue(!feature.place(level, generator, RandomSource.create(131), base), "Reject submerged terrain");
        for (var ice : List.of(Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.FROSTED_ICE)) {
            for (var floor : BlockPos.betweenClosed(base, base.offset(15, 0, 15))) {
                level.setBlock(floor, ice.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(floor.above(), Blocks.SNOW.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            test.assertFalse(feature.place(level, generator, RandomSource.create(131), base), "Reject snow over " + ice);
        }
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            level.setBlockAndUpdate(base.offset(x, 0, z), Blocks.GRASS_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(base.offset(x, 1, z), ((x / 2 + z / 2) % 2 == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState());
        }
        test.assertFalse(feature.place(level, generator, RandomSource.create(131), base),
                "Two-block shelves leave no safe one-block border");
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            var cover = x >= 12 ? Blocks.GRASS_BLOCK : Blocks.SNOW;
            if (x < 12 && type.equals("abandoned_outpost")) level.setBlockAndUpdate(base.offset(x, 0, z), Blocks.SAND.defaultBlockState());
            level.setBlockAndUpdate(base.offset(x, 1, z), cover.defaultBlockState());
        }
        for (int z = 4; z <= 12; z += 4) {
            int x = 2;
            level.setBlockAndUpdate(base.offset(x, 1, z), Blocks.OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(base.offset(x, 2, z), Blocks.OAK_LEAVES.defaultBlockState());
        }
        for (int x = 12; x < 15; x++) for (int z = 1; z < 15; z++) {
            var ground = base.offset(x, 2, z);
            level.setBlockAndUpdate(ground, (x + z) % 2 == 0 ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.POPPY.defaultBlockState());
        }
        // The lane can run along either side of this stand of trees.
        var success = false;
        for (int seed = 1; seed <= 12 && !success; seed++) success = feature.place(level, generator, RandomSource.create(seed), base);
        test.assertTrue(success, "Generate " + type + " on one snowy terrace, origin " + base + ", entities " + level.getChunkAt(base).getBlockEntitiesPos() + ", structure references " + level.getChunkAt(base).hasAnyStructureReferences());
        test.assertTrue(level.getBlockState(base.offset(2, 1, 8)).is(Blocks.OAK_LOG), "Keep standing trees");
        var positions = level.getChunkAt(base).getBlockEntitiesPos();
        var buildings = positions.stream().filter(pos -> DiscoverySalvage.table(level.getBlockEntity(pos)) != null).toList();
        test.assertTrue(config.buildings().isValueInRange(buildings.size()), "Building count matches configured range");
        test.assertTrue(!feature.place(level, generator, RandomSource.create(17), base), "Occupied chunk rejects second decoration");
        var facings = buildings.stream().map(pos -> level.getBlockState(pos).getValue(FacilityBlock.FACING)).distinct().toList();
        test.assertTrue(buildings.size() == 1 || facings.size() == 2 && facings.get(0) == facings.get(1).getOpposite(),
                "Doorways on opposite sides face the shared lane");
        int hallLevel = buildings.stream().map(level::getBlockState).filter(state -> state.is(CoreContent.TOWN_HALL.get()))
                .mapToInt(state -> TownHallBlock.stage(state).level).findFirst().orElse(0);
        for (var origin : buildings) {
            var marker = level.getBlockEntity(origin);
            var state = level.getBlockState(origin);
            test.assertTrue(state.getValue(net.sprocketgames.clockwork.core.building.MiniatureRuin.RUINED) == !config.active(), "Abandoned buildings use the ruined model");
            if (state.getBlock() instanceof FacilityBlock workplace) {
                int appearance = state.getValue(FacilityBlock.APPEARANCE);
                if (!config.active()) test.assertValueEqual(appearance, 1, "Ruins always use the Level 1 workplace");
                if (config.active() && hallLevel > 0) {
                    int lowest = workplace.kind().appearanceForLevel(Math.max(1, hallLevel - 1));
                    int highest = workplace.kind().appearanceForLevel(hallLevel);
                    test.assertTrue(appearance >= lowest && appearance <= highest, "Active workplace fits the Hall's tier");
                }
            }
            var saved = marker.saveWithFullMetadata(level.registryAccess());
            var restored = BlockEntity.loadStatic(origin,state,saved,level.registryAccess());
            test.assertValueEqual(DiscoverySalvage.table(restored), DiscoverySalvage.table(marker), "Salvage provenance survives save");
            test.assertTrue(TownHallData.get(level).at(level, origin) == null && FacilityBlock.find(level, origin, state) == null,
                    "Unowned plot does not register a colony or facility");
        }
        int siteY = buildings.getFirst().getY();
        for (var pos : BlockPos.betweenClosed(base,base.offset(15,5,15))) {
            var state = level.getBlockState(pos);
            test.assertTrue(!state.is(Blocks.OAK_FENCE), "No world-block perimeter");
            if (state.getBlock() instanceof FacilityBlock || state.is(CoreContent.TOWN_HALL.get()) || state.is(CoreContent.MINIATURE_STATUE.get())) {
                test.assertValueEqual(pos.getY(), siteY, "Every building and statue shares one elevation");
                var floor = level.getBlockState(pos.below());
                if (pos.getX() - base.getX() < 12 && type.equals("abandoned_outpost")) {
                    test.assertTrue(floor.is(Blocks.SAND), "Actual sand exposed under the plot");
                } else {
                    test.assertTrue(floor.is(Blocks.GRASS_BLOCK) && !floor.getValue(net.minecraft.world.level.block.SnowyBlock.SNOWY),
                            "Actual grass exposed with its normal tint under every tile");
                }
                for (var neighbor : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) {
                    test.assertTrue((level.getBlockState(neighbor.below()).is(Blocks.GRASS_BLOCK) || level.getBlockState(neighbor.below()).is(Blocks.SAND))
                            && !level.getBlockState(neighbor).is(Blocks.GRASS_BLOCK), "Level ground around every edge and corner");
                }
            }
        }
        var player = new WorkplaceGameTests.MenuPlayer(level,"Salvager");
        var box = new AABB(base).expandTowards(15,8,15);
        var residents = level.getEntitiesOfClass(DiscoveryResident.class, box);
        var statues = positions.stream().filter(pos -> level.getBlockEntity(pos) instanceof MiniatureStatueData).toList();
        test.assertTrue(config.residents().isValueInRange(config.active() ? residents.size() : statues.size()), "Population count");
        test.assertTrue(config.active() ? statues.isEmpty() : residents.isEmpty(), "Correct resident form");
        if (!statues.isEmpty()) {
            var pos = statues.getFirst();
            var statue = (MiniatureStatueData)level.getBlockEntity(pos);
            var name = statue.name();
            var trait = statue.getPersistentData().getStringOr("discovery_trait", "");
            var experience = statue.discoveryExperience();
            player.snapTo(pos.getCenter());
            level.getBlockState(pos).useItemOn(ItemStack.EMPTY, level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.UP, pos, false));
            var profile = (net.sprocketgames.clockwork.core.menu.DetailsMenu)player.containerMenu;
            test.assertFalse(profile.canRenameGolem() || profile.renameGolem(player, "Visitor"), "Discovery statue is read-only");
            test.assertTrue(profile.maintenance().condition() >= 35 && profile.maintenance().condition() <= 95,
                    "Generated statues have varying condition");
            test.assertTrue(profile.maintenance().lubrication() >= 20 && profile.maintenance().lubrication() <= 95,
                    "Generated statues have varying lubrication");
            test.assertTrue(profile.skills().stream().allMatch(s -> s.experience() == experience.getOrDefault(s.id(), 0)),
                    "Frozen profile displays the stored XP");
            player.closeContainer();
            var collector = ColonyAdvancementGameTests.connectPlayer(level, "Salvager" + (type.endsWith("outpost") ? "A" : "B"));
            collector.snapTo(pos.getCenter());
            collector.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            var award = ColonyAdvancementGameTests.progress(collector, "a_second_chance");
            test.assertFalse(award.isDone(), "Finding the statue does not award recovery");
            test.assertTrue(collector.gameMode.destroyBlock(pos), "Recover a discovery statue");
            test.assertTrue(ColonyAdvancementGameTests.progress(collector, "a_second_chance").isDone(), "The collector earns A Second Chance");
            var item = level.getEntitiesOfClass(ItemEntity.class,box).stream().map(ItemEntity::getItem)
                    .filter(s -> s.is(CoreContent.MINIATURE_STATUE_ITEM.get())).findFirst().orElseThrow();
            var identity = item.get(DataComponents.CUSTOM_DATA).copyTag();
            var record = GolemRecords.get(level).find(identity.read("golem",UUIDUtil.CODEC).orElseThrow(),
                    identity.read("token",UUIDUtil.CODEC).orElseThrow(),GolemRecords.Form.PORTABLE);
            test.assertTrue(name.equals(item.get(DataComponents.CUSTOM_NAME)) && record.startingTrait().name().equals(trait)
                    && record.experience().equals(experience),
                    "Recovered portable statue retains name, trait and XP");
            var visitor = ColonyAdvancementGameTests.connectPlayer(level, "Mover" + (type.endsWith("outpost") ? "A" : "B"));
            visitor.snapTo(pos.getCenter().add(1, 0, 0));
            visitor.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            visitor.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, item.copy());
            var floor = pos.below();
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            test.assertTrue(visitor.gameMode.useItemOn(visitor, level, visitor.getMainHandItem(), hand,
                    new net.minecraft.world.phys.BlockHitResult(floor.getCenter(), net.minecraft.core.Direction.UP, floor, false)).consumesAction(), "Place the recovered statue again");
            test.assertTrue(visitor.gameMode.destroyBlock(pos), "Collect the relocated statue");
            test.assertFalse(ColonyAdvancementGameTests.progress(visitor, "a_second_chance").isDone(), "Another player cannot earn discovery from a relocated statue");
            level.getServer().getPlayerList().remove(visitor);
            level.getServer().getPlayerList().remove(collector);
        }
        Runnable salvage = () -> {
            var origin = buildings.getFirst();
            test.assertTrue(player.gameMode.destroyBlock(origin), "Generated building can be dismantled");
            var drops = level.getEntitiesOfClass(ItemEntity.class,box).stream().map(ItemEntity::getItem)
                    .filter(s -> !s.is(CoreContent.MINIATURE_STATUE_ITEM.get())).toList();
            int total = drops.stream().mapToInt(ItemStack::getCount).sum();
            test.assertTrue(total == 2 || total == 3, "Salvage pays one modest material roll");
            test.assertTrue(drops.stream().noneMatch(s -> s.getItem() instanceof net.minecraft.world.item.BlockItem b
                    && (b.getBlock() instanceof FacilityBlock || b.getBlock() == CoreContent.TOWN_HALL.get())), "No functional building loot");
            test.assertTrue(level.isEmptyBlock(origin), "Salvaged origin cannot be collected twice");
        };
        if (!config.active()) {
            salvage.run();
            test.succeed();
        } else {
            var resident = residents.getFirst();
            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            test.assertTrue(resident.saveAsPassenger(saved), "Save the generated resident before first inspection");
            var snapshot = saved.buildResult();
            var restored = (DiscoveryResident) EntityType.loadEntityRecursive(snapshot, level, EntitySpawnReason.LOAD, entity -> entity);
            test.assertTrue(restored != null, "Reload the independent worker");
            var resaved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            restored.saveAsPassenger(resaved);
            var restoredTag = resaved.buildResult();
            for (var field : List.of("UUID", "clockwork_token", "resident_trait", "resident_skills", "workplace", "route")) {
                test.assertTrue(snapshot.contains(field) && snapshot.get(field).equals(restoredTag.get(field)),
                        "Resident retains " + field + " through reload");
            }
            player.snapTo(resident.position());
            resident.mobInteract(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            var profile = (net.sprocketgames.clockwork.core.menu.DetailsMenu)player.containerMenu;
            test.assertValueEqual(resident.statusKey(), "independent", "Independent Jade status");
            test.assertFalse(profile.canRenameGolem() || profile.renameGolem(player, "Visitor"), "Independent profile is read-only");
            test.assertTrue(profile.maintenance().condition() >= 35 && profile.maintenance().condition() <= 95,
                    "Generated residents have varying condition");
            test.assertTrue(profile.maintenance().lubrication() >= 20 && profile.maintenance().lubrication() <= 95,
                    "Generated residents have varying lubrication");
            var reward = new java.util.HashMap<net.minecraft.resources.Identifier,Integer>();
            for (var skill : profile.skills()) {
                if (skill.experience() > 0) reward.put(skill.id(), skill.experience());
                if (skill.level() == 5) test.assertTrue(resident.hasMastery(level, skill.id()), "World-generated mastery");
            }
            player.closeContainer();
            var starts = residents.stream().map(DiscoveryResident::position).toList();
            var moved = new java.util.concurrent.atomic.AtomicBoolean();
            test.startSequence().thenWaitUntil(() -> {
                if (java.util.stream.IntStream.range(0, residents.size()).anyMatch(i ->
                        starts.get(i).distanceToSqr(residents.get(i).position()) > 0.5)) moved.set(true);
                var first = residents.getFirst();
                test.assertTrue(moved.get(), "Residents travel, age " + first.tickCount + ", alive " + first.isAlive()
                        + ", from " + starts.getFirst() + ", at " + first.position());
                test.assertTrue(buildings.stream().anyMatch(pos -> level.getBlockEntity(pos) instanceof FacilityMarker f && f.active()),
                        "A resident arrived and activated its workplace");
            }).thenExecute(() -> {
                player.snapTo(resident.position());
                var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                while (resident.getWeatherState() != net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED) {
                    var water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                            net.minecraft.world.item.alchemy.Potions.WATER);
                    player.setItemInHand(hand, water);
                    var previous = resident.getWeatherState();
                    net.sprocketgames.clockwork.core.oxidation.WaterBottleOxidation.useOnGolem(
                            new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(player, hand, resident));
                    test.assertTrue(resident.getWeatherState() == previous.next(), "A bottle oxidizes the independent worker");
                }
            }).thenWaitUntil(() -> test.assertFalse(resident.isAlive(), "Fully oxidized resident freezes and leaves its route"))
              .thenExecute(() -> {
                var freezeAt = resident.blockPosition();
                test.assertTrue(level.getBlockEntity(freezeAt) instanceof MiniatureStatueData, "Recoverable frozen worker");
                test.assertTrue(player.gameMode.destroyBlock(freezeAt), "Collect frozen resident");
                var recovered = level.getEntitiesOfClass(ItemEntity.class, new AABB(freezeAt).inflate(2)).stream()
                        .map(ItemEntity::getItem).filter(s -> s.is(CoreContent.MINIATURE_STATUE_ITEM.get())).findFirst().orElseThrow();
                var tag = recovered.get(DataComponents.CUSTOM_DATA).copyTag();
                var entry = GolemRecords.get(level).find(resident.getUUID(), tag.read("token",UUIDUtil.CODEC).orElseThrow(), GolemRecords.Form.PORTABLE);
                test.assertTrue(entry != null && entry.settlement().isEmpty() && entry.experience().entrySet().containsAll(reward.entrySet())
                        && resident.getCustomName().equals(recovered.get(DataComponents.CUSTOM_NAME)), "Recovered identity, name and independent XP");
                salvage.run();
            }).thenSucceed();
        }
    }
}
