package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueItem;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineBlock;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineData;
import org.jspecify.annotations.Nullable;

final class ShrinkingMachineTests {
    private static final BlockPos PRESS = new BlockPos(1, 1, 1);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private ShrinkingMachineTests() {}

    static void statueCycle(GameTestHelper test) {
        var player = player(test, "PressOperator");
        var visitor = player(test, "PressVisitor");
        var input = new ItemStack(Blocks.WAXED_OXIDIZED_COPPER_GOLEM_STATUE);
        var name = Component.literal("Rivet");
        input.set(DataComponents.CUSTOM_NAME, name);
        input.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(CopperGolemStatueBlock.POSE, Pose.STAR));
        var expected = input.copy();
        test.setBlock(PRESS, CoreContent.SHRINKING_MACHINE.get());
        test.assertTrue(use(test, player, input).consumesAction(), "The press accepts a waxed statue");
        test.assertTrue(player.getItemInHand(HAND).isEmpty(), "Input is taken immediately");
        var pos = test.absolutePos(PRESS);
        var level = test.getLevel();
        var machine = (ShrinkingMachineData) level.getBlockEntity(pos);
        var packet = machine.getUpdatePacket();
        var snapshot = packet.getTag();
        var itemOps = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var display = snapshot.read("input", ItemStack.CODEC, itemOps).orElseThrow();
        test.assertTrue(ItemStack.matches(display, expected), "Any tracking player receives the same statue, name and pose");
        test.assertValueEqual(snapshot.getLongOr("visual_start", -1), level.getGameTime(), "Tracking players receive the authoritative start tick");

        var second = new ItemStack(Blocks.OXIDIZED_COPPER_GOLEM_STATUE);
        test.assertValueEqual(use(test, visitor, second), InteractionResult.CONSUME, "A simultaneous interaction is rejected");
        test.assertValueEqual(second.getCount(), 1, "The second user's item is untouched");
        player.snapTo(pos.getCenter().add(0, 0, 50));

        test.runAfterDelay(52, () -> test.assertTrue(drops(test).isEmpty(), "The tray presentation does not eject at tick 52"));
        test.runAfterDelay(59, () -> test.assertTrue(drops(test).isEmpty(), "No item is ejected before tick 60"));
        test.runAfterDelay(60, () -> {
            var drops = drops(test);
            test.assertValueEqual(drops.size(), 1, "The press ejects one item at tick 60");
            test.assertTrue(drops.getFirst().getZ() < pos.getZ(), "The output is in front of the tray");
            var output = drops.getFirst().getItem();
            test.assertTrue(output.is(CoreContent.MINIATURE_STATUE_ITEM.get()), "The output is a miniature statue");
            test.assertFalse(output.has(DataComponents.CUSTOM_NAME), "The miniature uses its default name");
            var tag = output.get(DataComponents.CUSTOM_DATA).copyTag();
            test.assertTrue(tag.getBooleanOr("waxed", false), "The miniature retains wax");
            test.assertValueEqual(tag.read("pose", Pose.CODEC).orElseThrow(), Pose.STAR, "The miniature retains the pose");
            var id = tag.read("golem", UUIDUtil.CODEC).orElseThrow();
            var token = tag.read("token", UUIDUtil.CODEC).orElseThrow();
            test.assertTrue(GolemRecords.get(level).find(id, token, GolemRecords.Form.PORTABLE) != null,
                    "The delivered statue has a valid registered identity");
            test.assertFalse(test.getBlockState(PRESS).getValue(ShrinkingMachineBlock.ACTIVE), "The machine returns to idle");
            test.assertTrue(machine.getUpdateTag(level.registryAccess()).isEmpty(), "The idle chamber has no specimen");
        });
        test.runAfterDelay(64, () -> {
            test.assertValueEqual(drops(test).size(), 1, "Only one statue is ejected");
            test.assertValueEqual(player.getInventory().countItem(CoreContent.MINIATURE_STATUE_ITEM.get()), 0,
                    "The output never enters the distant player's inventory");
            test.succeed();
        });
    }

    static void statueVariant(GameTestHelper test, Block vanilla, WeatherState expected, boolean waxed) {
        var player = player(test, "PressVariant");
        var facing = Direction.from2DDataValue(expected.ordinal());
        player.setYRot(facing.getOpposite().toYRot());
        player.snapTo(test.absolutePos(PRESS.relative(facing, 2)).getCenter());
        test.setBlock(PRESS.below(), Blocks.STONE);
        var machineItem = new ItemStack(CoreContent.SHRINKING_MACHINE_ITEM.get());
        var ground = test.absolutePos(PRESS.below());
        player.setItemInHand(HAND, machineItem);
        test.assertTrue(player.gameMode.useItemOn(player, test.getLevel(), machineItem, HAND,
                new BlockHitResult(ground.getCenter(), Direction.UP, ground, false)).consumesAction(), "Place the press");
        test.assertBlockProperty(PRESS, ShrinkingMachineBlock.FACING, facing);
        var input = new ItemStack(vanilla);
        input.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(CopperGolemStatueBlock.POSE, Pose.SITTING));
        test.assertTrue(use(test, player, input).consumesAction() && input.isEmpty(), "The statue is queued");
        test.assertBlockProperty(PRESS, ShrinkingMachineBlock.FACING, facing);
        test.runAfterDelay(60, () -> {
            var drop = drops(test).getFirst();
            var displacement = drop.position().subtract(test.absolutePos(PRESS).getCenter());
            test.assertTrue(displacement.dot(facing.getUnitVec3()) > 0.5, "The tray ejects on the placed front");
            test.assertBlockProperty(PRESS, ShrinkingMachineBlock.FACING, facing);
            var miniature = drop.getItem().copy();
            drop.discard();
            test.assertTrue(miniature.is(CoreContent.MINIATURE_STATUE_ITEM.get()), "The press outputs a miniature");
            test.assertValueEqual(MiniatureStatueItem.finish(miniature), expected, "The item keeps the oxidation stage");
            test.assertValueEqual(MiniatureStatueItem.pose(miniature), Pose.SITTING, "The item keeps the pose");

            var spot = PRESS.east();
            test.setBlock(spot.below(), Blocks.STONE);
            var statueGround = test.absolutePos(spot.below());
            player.setItemInHand(HAND, miniature);
            test.assertTrue(player.gameMode.useItemOn(player, test.getLevel(), miniature, HAND,
                    new BlockHitResult(statueGround.getCenter(), Direction.UP, statueGround, false)).consumesAction(), "Place the miniature");
            var placed = (MiniatureStatueData) test.getLevel().getBlockEntity(test.absolutePos(spot));
            test.assertValueEqual(placed.finish(), expected, "The placed statue keeps the oxidation stage");
            test.assertValueEqual(placed.waxed(), waxed, "The placed statue keeps its wax condition");
            test.assertBlockProperty(spot, CopperGolemStatueBlock.POSE, Pose.SITTING);
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(spot)), "Pick up the miniature again");
            var recovered = drops(test).stream().filter(item -> item.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get()))
                    .findFirst().orElseThrow().getItem();
            test.assertValueEqual(MiniatureStatueItem.finish(recovered), expected, "Packing keeps the oxidation stage");
            test.succeed();
        });
    }

    static void cageResume(GameTestHelper test) {
        var player = player(test, "CageOperator");
        var level = test.getLevel();
        var sheep = EntityType.SHEEP.create(level, EntitySpawnReason.TRIGGERED);
        sheep.setColor(DyeColor.BLUE);
        sheep.setCustomName(Component.literal("Bluebell"));
        var animal = AnimalData.capture(sheep);
        test.setBlock(PRESS, CoreContent.SHRINKING_MACHINE.get());
        test.assertTrue(use(test, player, animal.store(new ItemStack(CoreContent.CAGE.get()))).consumesAction(), "The press accepts the occupied cage");

        var pos = test.absolutePos(PRESS);
        test.runAfterDelay(20, () -> {
            var machine = (ShrinkingMachineData) level.getBlockEntity(pos);
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            var state = machine.getBlockState();
            test.assertValueEqual(saved.getIntOr("elapsed", -1), 20, "Elapsed ticks are saved");
            level.removeBlockEntity(pos);
            test.runAfterDelay(15, () -> {
                var loaded = new ShrinkingMachineData(pos, state);
                loaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
                level.setBlockEntity(loaded);
                test.assertValueEqual(AnimalData.read(loaded.displayInput()), animal, "An interrupted cycle retains the occupied cage");
                test.assertValueEqual(loaded.getUpdateTag(level.registryAccess()).getLongOr("visual_start", -1),
                        level.getGameTime() - 20, "The reloaded animation resumes at its saved position");
            });
        });
        test.runAfterDelay(74, () -> test.assertTrue(drops(test).isEmpty(), "The paused ticks do not advance the operation"));
        test.runAfterDelay(75, () -> {
            var drops = drops(test);
            test.assertValueEqual(drops.size(), 1, "The machine ejects only the miniature");
            var miniature = drops.stream().map(ItemEntity::getItem)
                    .filter(item -> item.is(CoreContent.MINIATURE_ANIMAL_ITEM.get())).findFirst().orElseThrow();
            test.assertValueEqual(AnimalData.read(miniature), animal, "Species, wool color and name survive the interruption");
        });
        test.runAfterDelay(80, () -> {
            test.assertValueEqual(drops(test).size(), 1, "The reloaded machine ejects only once");
            test.succeed();
        });
    }

    static void breakRefund(GameTestHelper test) {
        var player = player(test, "PressBreaker");
        var input = new ItemStack(Blocks.OXIDIZED_COPPER_GOLEM_STATUE);
        input.set(DataComponents.CUSTOM_NAME, Component.literal("Return me"));
        var expected = input.copy();
        test.setBlock(PRESS, CoreContent.SHRINKING_MACHINE.get());
        test.assertTrue(use(test, player, input).consumesAction(), "Start the cycle before breaking the press");
        test.runAfterDelay(53, () -> {
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(PRESS)), "A player can break an active press");
            test.assertValueEqual(drops(test).stream().mapToInt(drop -> ItemStack.matches(drop.getItem(), expected) ? 1 : 0).sum(),
                    1, "Breaking returns the original input exactly once");
            test.setBlock(PRESS, CoreContent.SHRINKING_MACHINE.get());
        });
        test.runAfterDelay(65, () -> {
            test.assertTrue(player.getItemInHand(HAND).isEmpty(), "Breaking after the visual landing cancels the old result");
            test.assertFalse(drops(test).stream().anyMatch(drop -> drop.getItem().is(CoreContent.MINIATURE_STATUE_ITEM.get())),
                    "The cancelled cycle never drops a miniature");
            test.succeed();
        });
    }

    static void skylight(GameTestHelper test) {
        var level = test.getLevel();
        var light = level.getChunkSource().getLightEngine();
        var pos = test.absolutePos(PRESS);
        var player = player(test, "PressLight");
        test.setBlock(PRESS.below(), Blocks.STONE);
        test.setBlock(PRESS, CoreContent.SHRINKING_MACHINE.get());
        test.assertValueEqual(test.getBlockState(PRESS).getLightDampening(), 0, "The idle press lets skylight through");

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(level.getBrightness(LightLayer.SKY, pos), 15, "Idle press skylight"))
                .thenExecute(() -> {
                    var statue = new ItemStack(Blocks.OXIDIZED_COPPER_GOLEM_STATUE);
                    test.assertTrue(use(test, player, statue).consumesAction(), "Start the press");
                    test.assertTrue(test.getBlockState(PRESS).getValue(ShrinkingMachineBlock.ACTIVE), "The press is running");
                    test.assertValueEqual(test.getBlockState(PRESS).getLightDampening(), 0, "The running press lets skylight through");
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    test.assertValueEqual(level.getBrightness(LightLayer.SKY, pos), 15, "The animated press samples full skylight");
                    var section = SectionPos.of(pos);
                    var sky = light.getLayerListener(LightLayer.SKY).getDataLayerData(section).copy();
                    sky.set(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, 14);
                    light.queueSectionData(LightLayer.SKY, section, sky);
                })
                .thenWaitUntil(() -> test.assertValueEqual(level.getBrightness(LightLayer.SKY, pos), 14, "An old shadow is present"))
                .thenExecute(() -> test.assertTrue(player.gameMode.destroyBlock(pos), "Break the running press"))
                .thenWaitUntil(() -> {
                    test.assertBlockPresent(Blocks.AIR, PRESS);
                    test.assertValueEqual(level.getBrightness(LightLayer.SKY, pos), 15, "Breaking the press clears the old shadow");
                })
                .thenSucceed();
    }

    static ItemStack portable(GameTestHelper test, @Nullable Component name) {
        var entry = GolemRecords.get(test.getLevel()).createPortable();
        var tag = new CompoundTag();
        tag.store("golem", UUIDUtil.CODEC, entry.id());
        tag.store("token", UUIDUtil.CODEC, entry.token());
        var item = new ItemStack(CoreContent.MINIATURE_STATUE_ITEM.get());
        item.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        item.set(DataComponents.CUSTOM_NAME, name);
        return item;
    }

    private static ServerPlayer player(GameTestHelper test, String name) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.snapTo(test.absolutePos(PRESS).getCenter());
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return player;
    }

    private static InteractionResult use(GameTestHelper test, ServerPlayer player, ItemStack input) {
        var target = test.absolutePos(PRESS);
        player.setItemInHand(HAND, input);
        return player.gameMode.useItemOn(player, test.getLevel(), input, HAND,
                new BlockHitResult(target.getCenter(), Direction.UP, target, false));
    }

    private static List<ItemEntity> drops(GameTestHelper test) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(PRESS)).inflate(2));
    }
}
