package net.sprocketgames.clockwork.test;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CopperGolemStatueBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

final class OxidationGameTests {
    private static final BlockPos COPPER = new BlockPos(1, 1, 1);
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;

    private OxidationGameTests() {
    }

    static void blockStagesAndBottles(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        test.setBlock(COPPER, Blocks.COPPER_BLOCK);
        for (Block stage : new Block[] {Blocks.EXPOSED_COPPER, Blocks.WEATHERED_COPPER, Blocks.OXIDIZED_COPPER}) {
            player.setItemInHand(OFF, waterBottle());
            test.assertTrue(clickBlock(test, player, COPPER, OFF).consumesAction(), "Block interaction should succeed");
            test.assertBlockPresent(stage, COPPER);
            test.assertTrue(player.getItemInHand(OFF).is(Items.GLASS_BOTTLE), "Survival should return the empty bottle to the used hand");
        }

        player.setItemInHand(OFF, waterBottle());
        clickBlock(test, player, COPPER, OFF);
        test.assertBlockPresent(Blocks.OXIDIZED_COPPER, COPPER);
        test.assertTrue(player.getItemInHand(OFF).is(Items.POTION), "Fully oxidized copper should leave the water bottle full");

        ServerPlayer creative = player(test, GameType.CREATIVE);
        test.setBlock(COPPER, Blocks.CUT_COPPER);
        creative.setItemInHand(MAIN, waterBottle());
        clickBlock(test, creative, COPPER, MAIN);
        test.assertBlockPresent(Blocks.EXPOSED_CUT_COPPER, COPPER);
        test.assertTrue(creative.getItemInHand(MAIN).is(Items.POTION), "Creative should keep the water bottle");
        test.assertFalse(creative.getInventory().contains(new ItemStack(Items.GLASS_BOTTLE)), "Creative should receive no empty bottle");
        test.succeed();
    }

    static void waxAxeAndIneligibleTargets(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        test.setBlock(COPPER, Blocks.EXPOSED_COPPER);
        player.setItemInHand(MAIN, new ItemStack(Items.HONEYCOMB));
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.WAXED_EXPOSED_COPPER, COPPER);

        player.setItemInHand(MAIN, waterBottle());
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.WAXED_EXPOSED_COPPER, COPPER);
        test.assertTrue(player.getItemInHand(MAIN).is(Items.POTION), "Waxed copper should leave the water bottle full");

        player.setItemInHand(MAIN, new ItemStack(Items.IRON_AXE));
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.EXPOSED_COPPER, COPPER);
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.COPPER_BLOCK, COPPER);
        test.assertValueEqual(player.getItemInHand(MAIN).getDamageValue(), 2, "Vanilla axe wear");

        player.setItemInHand(MAIN, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.COPPER_BLOCK, COPPER);
        test.assertTrue(player.getItemInHand(MAIN).is(Items.POTION), "A different potion should be untouched");

        ServerPlayer spectator = player(test, GameType.SPECTATOR);
        spectator.setItemInHand(MAIN, waterBottle());
        clickBlock(test, spectator, COPPER, MAIN);
        test.assertBlockPresent(Blocks.COPPER_BLOCK, COPPER);
        test.assertTrue(spectator.getItemInHand(MAIN).is(Items.POTION), "Spectator should keep the water bottle");

        test.setBlock(COPPER, Blocks.STONE);
        player.setItemInHand(MAIN, waterBottle());
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockPresent(Blocks.STONE, COPPER);
        test.assertTrue(player.getItemInHand(MAIN).is(Items.POTION), "Stone should leave the water bottle full");
        test.succeed();
    }

    static void doorAndDoubleChest(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        BlockPos upper = COPPER.above();
        var door = Blocks.COPPER_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        test.setBlock(COPPER.below(), Blocks.STONE);
        test.setBlock(COPPER, door);
        test.setBlock(upper, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        player.setItemInHand(MAIN, waterBottle());
        clickBlock(test, player, upper, MAIN);
        test.assertBlockState(COPPER, Blocks.EXPOSED_COPPER_DOOR.withPropertiesOf(door));
        test.assertBlockState(upper, Blocks.EXPOSED_COPPER_DOOR.withPropertiesOf(door).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        test.assertTrue(player.getItemInHand(MAIN).is(Items.GLASS_BOTTLE), "Both door halves should use one bottle");

        var chest = Blocks.COPPER_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        BlockPos left = new BlockPos(1, 1, 3);
        BlockPos right = left.east();
        test.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        test.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        ChestBlockEntity leftChest = test.getBlockEntity(left, ChestBlockEntity.class);
        ChestBlockEntity rightChest = test.getBlockEntity(right, ChestBlockEntity.class);
        leftChest.setItem(0, new ItemStack(Items.COPPER_INGOT, 7));
        rightChest.setItem(0, new ItemStack(Items.IRON_INGOT, 11));

        player.setItemInHand(MAIN, waterBottle());
        clickBlock(test, player, right, MAIN);
        var exposed = Blocks.EXPOSED_COPPER_CHEST.withPropertiesOf(chest);
        test.assertBlockState(left, exposed.setValue(ChestBlock.TYPE, ChestType.LEFT));
        test.assertBlockState(right, exposed.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        test.assertTrue(leftChest == test.getBlockEntity(left, ChestBlockEntity.class)
                && rightChest == test.getBlockEntity(right, ChestBlockEntity.class), "Both chest inventories should stay in place");
        test.assertValueEqual(leftChest.getItem(0).getCount(), 7, "Left chest inventory");
        test.assertValueEqual(rightChest.getItem(0).getCount(), 11, "Right chest inventory");
        test.assertTrue(player.getItemInHand(MAIN).is(Items.GLASS_BOTTLE), "Both chest halves should use one bottle");
        test.succeed();
    }

    static void statueData(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        var state = Blocks.WEATHERED_COPPER_GOLEM_STATUE.defaultBlockState()
                .setValue(CopperGolemStatueBlock.FACING, Direction.EAST)
                .setValue(CopperGolemStatueBlock.POSE, CopperGolemStatueBlock.Pose.SITTING)
                .setValue(CopperGolemStatueBlock.WATERLOGGED, true);
        test.setBlock(COPPER, state);
        CopperGolemStatueBlockEntity statue = test.getBlockEntity(COPPER, CopperGolemStatueBlockEntity.class);
        var golem = test.spawnWithNoFreeWill(EntityType.COPPER_GOLEM, new BlockPos(2, 1, 2));
        Component name = Component.literal("Rivet");
        golem.setCustomName(name);
        statue.createStatue(golem);
        golem.discard();

        player.setItemInHand(MAIN, waterBottle());
        clickBlock(test, player, COPPER, MAIN);
        test.assertBlockState(COPPER, Blocks.OXIDIZED_COPPER_GOLEM_STATUE.withPropertiesOf(state));
        test.assertTrue(statue == test.getBlockEntity(COPPER, CopperGolemStatueBlockEntity.class), "The statue should keep its block entity");
        ItemStack statueItem = statue.getItem(new ItemStack(Items.OXIDIZED_COPPER_GOLEM_STATUE), CopperGolemStatueBlock.Pose.SITTING);
        test.assertValueEqual(statueItem.get(DataComponents.CUSTOM_NAME), name, "Statue name on pickup");
        test.succeed();
    }

    static void golemStagesAndWax(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        var golem = test.spawnWithNoFreeWill(EntityType.COPPER_GOLEM, COPPER);
        player.setItemInHand(MAIN, new ItemStack(Items.HONEYCOMB));
        golemClick(player, golem, MAIN);
        test.assertTrue(player.getItemInHand(MAIN).isEmpty(), "Vanilla honeycomb should be used");

        player.setItemInHand(MAIN, waterBottle());
        golemClick(player, golem, MAIN);
        test.assertValueEqual(golem.getWeatherState(), WeatherState.UNAFFECTED, "Waxed golem oxidation");
        test.assertTrue(player.getItemInHand(MAIN).is(Items.POTION), "Waxed golem should leave the water bottle full");
        player.setItemInHand(MAIN, new ItemStack(Items.IRON_AXE));
        golemClick(player, golem, MAIN);
        test.assertValueEqual(player.getItemInHand(MAIN).getDamageValue(), 1, "Unwaxing should wear the vanilla axe");

        golem.setCustomName(Component.literal("Rivet"));
        for (WeatherState stage : new WeatherState[] {WeatherState.EXPOSED, WeatherState.WEATHERED, WeatherState.OXIDIZED}) {
            player.setItemInHand(OFF, waterBottle());
            golemClick(player, golem, OFF);
            test.assertValueEqual(golem.getWeatherState(), stage, "Golem oxidation after one bottle");
            test.assertTrue(player.getItemInHand(OFF).is(Items.GLASS_BOTTLE), "Survival should return the empty bottle to the used hand");
        }

        player.setItemInHand(OFF, waterBottle());
        golemClick(player, golem, OFF);
        test.assertTrue(player.getItemInHand(OFF).is(Items.POTION), "Fully oxidized golem should leave the water bottle full");
        test.assertValueEqual(golem.getCustomName(), Component.literal("Rivet"), "The living golem keeps its name");

        golemClick(player, golem, MAIN);
        test.assertValueEqual(golem.getWeatherState(), WeatherState.WEATHERED, "Vanilla axe should reverse one golem stage");

        ServerPlayer creative = player(test, GameType.CREATIVE);
        creative.setItemInHand(MAIN, waterBottle());
        golemClick(creative, golem, MAIN);
        test.assertValueEqual(golem.getWeatherState(), WeatherState.OXIDIZED, "Creative can oxidize the golem");
        test.assertTrue(creative.getItemInHand(MAIN).is(Items.POTION), "Creative should keep the water bottle");
        test.assertFalse(creative.getInventory().contains(new ItemStack(Items.GLASS_BOTTLE)), "Creative should receive no empty bottle");
        test.succeed();
    }

    static void sameTickPlayers(GameTestHelper test) {
        ServerPlayer first = player(test, GameType.SURVIVAL);
        ServerPlayer second = player(test, GameType.SURVIVAL);
        var golem = test.spawnWithNoFreeWill(EntityType.COPPER_GOLEM, new BlockPos(2, 1, 2));
        golem.setWeatherState(WeatherState.WEATHERED);
        test.setBlock(COPPER, Blocks.WEATHERED_COPPER);

        first.setItemInHand(MAIN, waterBottle());
        second.setItemInHand(MAIN, waterBottle());
        clickBlock(test, first, COPPER, MAIN);
        clickBlock(test, second, COPPER, MAIN);
        test.assertBlockPresent(Blocks.OXIDIZED_COPPER, COPPER);
        test.assertTrue(first.getItemInHand(MAIN).is(Items.GLASS_BOTTLE), "First player should pay for the last block stage");
        test.assertTrue(second.getItemInHand(MAIN).is(Items.POTION), "Second player should keep the bottle");

        first.setItemInHand(MAIN, waterBottle());
        golemClick(first, golem, MAIN);
        golemClick(second, golem, MAIN);
        test.assertValueEqual(golem.getWeatherState(), WeatherState.OXIDIZED, "One player should apply the last golem stage");
        test.assertTrue(first.getItemInHand(MAIN).is(Items.GLASS_BOTTLE), "First player should pay for the last golem stage");
        test.assertTrue(second.getItemInHand(MAIN).is(Items.POTION), "Second player should keep the bottle");
        test.succeed();
    }

    static void protectedInteractions(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        var golem = test.spawnWithNoFreeWill(EntityType.COPPER_GOLEM, new BlockPos(2, 1, 2));
        test.setBlock(COPPER, Blocks.COPPER_BLOCK);
        player.setItemInHand(MAIN, waterBottle());
        var claims = new ClaimProtection(player);
        NeoForge.EVENT_BUS.register(claims);
        try {
            clickBlock(test, player, COPPER, MAIN);
            golemClick(player, golem, MAIN);
        } finally {
            NeoForge.EVENT_BUS.unregister(claims);
        }
        test.assertBlockPresent(Blocks.COPPER_BLOCK, COPPER);
        test.assertValueEqual(golem.getWeatherState(), WeatherState.UNAFFECTED, "Protected golem oxidation");
        test.assertTrue(player.getItemInHand(MAIN).is(Items.POTION), "Denied interactions should leave the bottle full");
        test.succeed();
    }

    static void oxidationSplash(GameTestHelper test) {
        ServerPlayer player = player(test, GameType.SURVIVAL);
        var golem = test.spawnWithNoFreeWill(EntityType.COPPER_GOLEM, new BlockPos(2, 1, 2));
        var sounds = new SplashSounds();
        test.setBlock(COPPER, Blocks.WAXED_COPPER_BLOCK);
        player.setItemInHand(MAIN, waterBottle());
        NeoForge.EVENT_BUS.register(sounds);
        try {
            clickBlock(test, player, COPPER, MAIN);
            test.assertValueEqual(sounds.events.size(), 0, "Splash count on waxed copper");

            test.setBlock(COPPER, Blocks.WEATHERED_COPPER);
            clickBlock(test, player, COPPER, MAIN);
            test.assertValueEqual(sounds.events.size(), 1, "Splash count after advancing the copper block");
            var blockSound = (PlayLevelSoundEvent.AtPosition) sounds.events.getFirst();
            test.assertValueEqual(blockSound.getPosition(), Vec3.atCenterOf(test.absolutePos(COPPER)), "Copper splash position");

            player.setItemInHand(MAIN, waterBottle());
            clickBlock(test, player, COPPER, MAIN);
            test.assertValueEqual(sounds.events.size(), 1, "Splash count after clicking fully oxidized copper");

            golemClick(player, golem, MAIN);
            test.assertValueEqual(sounds.events.size(), 2, "Splash count after advancing the golem");
            var golemSound = (PlayLevelSoundEvent.AtEntity) sounds.events.getLast();
            test.assertValueEqual(golemSound.getEntity(), golem, "Golem splash source");
            for (var sound : sounds.events) {
                test.assertValueEqual(sound.getSource(), SoundSource.BLOCKS, "Splash sound category");
                test.assertValueEqual(sound.getOriginalPitch(), 1.0F, "Splash pitch");
                test.assertValueEqual(sound.getOriginalVolume(), 1.0F, "Splash volume");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(sounds);
        }
        test.succeed();
    }

    private static ServerPlayer player(GameTestHelper test, GameType type) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "ClockworkTest"));
        player.gameMode.changeGameModeForPlayer(type);
        return player;
    }

    private static ItemStack waterBottle() {
        return PotionContents.createItemStack(Items.POTION, Potions.WATER);
    }

    private static InteractionResult clickBlock(GameTestHelper test, ServerPlayer player, BlockPos relativePos, InteractionHand hand) {
        BlockPos pos = test.absolutePos(relativePos);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit);
    }

    private static void golemClick(ServerPlayer player, CopperGolem golem, InteractionHand hand) {
        player.interactOn(golem, hand, Vec3.ZERO);
    }

    public static final class SplashSounds {
        private final List<PlayLevelSoundEvent> events = new ArrayList<>();

        @SubscribeEvent
        public void atPosition(PlayLevelSoundEvent.AtPosition event) {
            recordSplash(event);
        }

        @SubscribeEvent
        public void atEntity(PlayLevelSoundEvent.AtEntity event) {
            recordSplash(event);
        }

        private void recordSplash(PlayLevelSoundEvent event) {
            if (event.getSound() != null && event.getSound().value().equals(SoundEvents.GENERIC_SPLASH)) {
                events.add(event);
            }
        }
    }

    public static final class ClaimProtection {
        private final ServerPlayer player;

        private ClaimProtection(ServerPlayer player) {
            this.player = player;
        }

        @SubscribeEvent
        public void onBlockInteraction(PlayerInteractEvent.RightClickBlock event) {
            if (event.getEntity() == player) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public void onEntityInteraction(PlayerInteractEvent.EntityInteract event) {
            if (event.getEntity() == player) {
                event.setCanceled(true);
            }
        }
    }
}
