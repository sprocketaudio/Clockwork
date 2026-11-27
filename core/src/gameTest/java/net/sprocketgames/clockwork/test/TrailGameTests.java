package net.sprocketgames.clockwork.test;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.townhall.TownHallFence;
import net.sprocketgames.clockwork.core.trail.GolemTrails;
import net.sprocketgames.clockwork.core.trail.TrailData;

import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class TrailGameTests {
    private TrailGameTests() {}

    static void grassWear(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkTrails");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        for (int x = 5; x <= 14; x++) {
            test.setBlock(new BlockPos(x, 0, 5), Blocks.GRASS_BLOCK);
        }
        var start = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(6, 1, 5)));
        var end = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(12, 1, 5)));
        var ground = test.absolutePos(new BlockPos(9, 0, 5));
        var chunk = level.getChunkAt(ground);
        var golem = recruit(test, player, STATUE);
        golem.snapTo(start);
        var first = new int[1];
        test.startSequence().thenExecuteAfter(20, () -> {
            test.assertTrue(chunk.getExistingDataOrNull(GolemTrails.WEAR) == null, "Standing still leaves grass intact");
            walk(test, golem, end);
        }).thenWaitUntil(() -> test.assertTrue(golem.getX() > ground.getX() + 1.25,
                "Cross the grass once, currently at " + test.relativeVec(golem.position())))
                .thenExecute(() -> {
                    var data = chunk.getExistingDataOrNull(GolemTrails.WEAR);
                    test.assertTrue(data != null, "A real walk records wear");
                    var track = surface(data, ground);
                    first[0] = track.wear()[4 * TrailData.SIDE + 4];
                    test.assertTrue(first[0] > 0, "Wear follows the middle of the walking route");
                    for (int i = 0; i < TrailData.SIDE; i++) {
                        test.assertTrue(track.wear()[i] == 0 && track.wear()[8 * TrailData.SIDE + i] == 0,
                                "The track leaves grass at both sides of the block");
                    }
                    walk(test, golem, start);
                }).thenWaitUntil(() -> test.assertTrue(golem.getX() < ground.getX() - 0.25,
                        "Walk back over the same track, currently at " + test.relativeVec(golem.position())))
                .thenExecute(() -> {
                    var data = chunk.getData(GolemTrails.WEAR);
                    var track = surface(data, ground);
                    test.assertTrue(track.wear()[4 * TrailData.SIDE + 4] > first[0], "Repeated walking darkens the same track");
                    test.assertTrue(level.getBlockState(ground).is(Blocks.GRASS_BLOCK), "The trail is an overlay on ordinary grass");
                    var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                    data.serialize(output);
                    var restored = new TrailData();
                    restored.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
                    test.assertTrue(Arrays.equals(surface(restored, ground).wear(), track.wear()), "Saved wear restores with the same shape");
                }).thenSucceed();
    }

    static void farmWear(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkFarmTrails");
        var plot = new BlockPos(7, 1, 7);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        for (var ground : BlockPos.betweenClosed(plot.below().north(), plot.below().offset(1, 0, 1))) {
            test.setBlock(ground, Blocks.GRASS_BLOCK);
        }
        player.setYRot(Direction.SOUTH.toYRot());
        place(test, player, plot, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = FacilityBlock.find(level, test.absolutePos(plot), test.getBlockState(plot));
        stockGrowerTool(farm);
        use(test, player, plot, new ItemStack(Items.WHEAT_SEEDS));
        var worker = recruit(test, player, plot.north(3));
        test.assertTrue(ColoniesData.get(level).assign(farm, worker.getUUID()), "Assign the farmer");
        worker.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        var end = farm.plot().origin().offset(1, -1, 1);
        test.succeedWhen(() -> {
            var chunk = level.getChunkAt(end);
            var data = chunk.getExistingDataOrNull(GolemTrails.WEAR);
            var samples = data == null ? java.util.List.<TrailData.Surface>of() : data.surfaces(end.getY() >> 4);
            test.assertTrue(samples.stream().anyMatch(sample -> sample.position(chunk.getPos()).equals(end)
                            && hasVisibleWear(sample)), "Repeated patrols leave visible wear inside the Farm at "
                            + worker.position() + ", grounded " + worker.onGround());
        });
    }

    private static boolean hasVisibleWear(TrailData.Surface surface) {
        for (byte wear : surface.wear()) {
            if (wear >= 19) return true;
        }
        return false;
    }

    static void fenceRemoval(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkFence");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var origin = test.absolutePos(HALL);
        var corner = origin.offset(-15, 0, -15);
        test.assertValueEqual(edges(level, corner), (int)(TownHallFence.NORTH | TownHallFence.WEST),
                "The fence turns the corner of the usable area");
        test.assertValueEqual(edges(level, corner.east()), (int)TownHallFence.NORTH, "The north side continues along the boundary");
        test.assertValueEqual(edges(level, corner.south()), (int)TownHallFence.WEST, "The west side continues along the boundary");
        test.assertValueEqual(edges(level, origin), 0, "There is no fence across the middle of the colony");
        var column = test.absolutePos(new BlockPos(10, 0, 10));
        var surface = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
        int baseY = Math.max(level.getHeight(surface, column.getX(), column.getZ()),
                Math.max(level.getHeight(surface, column.west().getX(), column.getZ()),
                        level.getHeight(surface, column.east().getX(), column.getZ())));
        var terrain = new BlockPos(column.getX(), baseY, column.getZ());
        var step = terrain.above();
        level.setBlockAndUpdate(terrain, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(step.west(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(terrain.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(step, Blocks.STONE.defaultBlockState());
        var chunk = level.getChunkAt(step);
        int x = step.getX() & 15, z = step.getZ() & 15;
        test.assertValueEqual(TownHallFence.groundHeight(level, chunk, x, z, TownHallFence.NORTH), step.getY(),
                "Fence follows ordinary terrain changes");
        var warehouse = net.sprocketgames.clockwork.colonies.ColoniesContent.WAREHOUSE.get();
        var blockingTile = warehouse.getStateDefinition().getPossibleStates().stream()
                .filter(state -> state.blocksMotion()).findFirst().orElseThrow();
        level.setBlockAndUpdate(step.above(), blockingTile);
        test.assertValueEqual(chunk.getHeight(surface, x, z), step.getY() + 1, "Warehouse occupies the heightmap column");
        test.assertValueEqual(TownHallFence.groundHeight(level, chunk, x, z, TownHallFence.NORTH), step.getY(),
                "Fence height ignores miniature buildings");
        level.setBlockAndUpdate(step.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(step.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(step, Blocks.AIR.defaultBlockState());
        test.assertValueEqual(TownHallFence.groundHeight(level, chunk, x, z, TownHallFence.NORTH), step.getY(),
                "A single hole between equal neighbouring fence columns is bridged");
        for (var block : java.util.List.of(step.west(), step.east(), terrain, terrain.east())) {
            level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
        }
        TownHallData.get(level).remove(level, origin);
        test.assertValueEqual(edges(level, corner), 0, "Removing a colony removes its fence");
        test.succeed();
    }

    static void grassRecovery(GameTestHelper test) {
        var level = test.getLevel();
        var player = new MenuPlayer(level, "ClockworkGrassRecovery");
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var colony = TownHallData.get(level).at(level, test.absolutePos(HALL));
        var quiet = test.absolutePos(new BlockPos(5, 0, 5));
        var busy = (quiet.getX() & 15) < 14 ? quiet.east(2) : quiet.west(2);
        level.setBlockAndUpdate(quiet, Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(busy, Blocks.GRASS_BLOCK.defaultBlockState());
        var chunk = level.getChunkAt(quiet);
        GolemTrails.tread(level, colony, Vec3.atBottomCenterOf(quiet.above()));
        for (int i = 0; i < 30; i++) {
            GolemTrails.tread(level, colony, Vec3.atBottomCenterOf(busy.above()));
        }
        int center = 4 * TrailData.SIDE + 4;
        var data = chunk.getData(GolemTrails.WEAR);
        int quietWear = surface(data, quiet).wear()[center];
        test.assertTrue(quietWear > 0, "An isolated footstep records wear");
        test.runAtTickTime(400, () -> {
            for (int i = 0; i < 4; i++) {
                GolemTrails.tread(level, colony, Vec3.atBottomCenterOf(busy.above()));
            }
        });
        test.runAtTickTime(810, () -> {
            int recovered = surface(data, quiet).wear()[center];
            test.assertTrue(recovered > 0 && recovered < quietWear, "Unvisited grass recovers gradually");
            test.assertTrue(surface(data, busy).wear()[center] > recovered, "Repeated footsteps keep a route worn");

            var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            data.serialize(output);
            var saved = output.buildResult();
            test.assertTrue(saved.contains("recovery_tick"), "The recovery clock is saved with the wear");
            saved.putLong("recovery_tick", level.getGameTime() - 48_000);
            data.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            test.assertTrue(surface(data, quiet).wear()[center] == recovered, "Saved wear loads before recovery resumes");
        });
        test.runAtTickTime(1220, () -> {
            test.assertTrue(!hasSurface(data, quiet) && !hasSurface(data, busy),
                    "Long-unused tracks are cleared from the chunk data");
            test.assertTrue(level.getBlockState(quiet).is(Blocks.GRASS_BLOCK), "Recovery leaves the grass block unchanged");
            test.succeed();
        });
    }

    static int edges(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        var mask = TownHallFence.edgesFor(level, new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4));
        return mask.length == 0 ? 0 : mask[(pos.getZ() & 15) * 16 + (pos.getX() & 15)];
    }

    private static TrailData.Surface surface(TrailData data, BlockPos pos) {
        var chunk = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
        return data.surfaces(pos.getY() >> 4).stream().filter(surface -> surface.position(chunk).equals(pos)).findFirst().orElseThrow();
    }

    private static boolean hasSurface(TrailData data, BlockPos pos) {
        var chunk = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
        return data.surfaces(pos.getY() >> 4).stream().anyMatch(surface -> surface.position(chunk).equals(pos));
    }

    private static void walk(GameTestHelper test, MiniatureGolem golem, Vec3 target) {
        var route = golem.getNavigation().createPath(BlockPos.containing(target), 0);
        test.assertTrue(route != null && route.canReach() && golem.getNavigation().moveTo(route, 1), "Start walking across the grass");
    }
}
