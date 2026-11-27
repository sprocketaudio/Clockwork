package net.sprocketgames.clockwork.test;

import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.Planting;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.CoreContent;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class BalanceTests {
    private BalanceTests() {}

    static void weights(GameTestHelper test) {
        var catalog = MineCatalog.get(test.getLevel().getServer());
        for (Planting plant : catalog.plantings()) {
            var input = plant.input();
            if (input == Items.FERN || input == Items.DEAD_BUSH) continue;
            int[] expected;
            if (input == Items.POTATO) {
                expected = new int[] {99, 1};
            } else if (input == Items.OAK_SAPLING || input == Items.DARK_OAK_SAPLING) {
                expected = new int[] {80, 10, 5, 5};
            } else {
                expected = switch (plant.outputs().size()) {
                    case 2 -> new int[] {80, 20};
                    case 3 -> new int[] {80, 15, 5};
                    default -> new int[] {100};
                };
            }
            var counts = new HashMap<Item, Integer>();
            for (int roll = 0; roll < 100; roll++) {
                int fixed = roll;
                var random = new LegacyRandomSource(0) {
                    @Override public int nextInt(int bound) {
                        test.assertValueEqual(bound, 100, "Total weight for " + plant);
                        return fixed;
                    }
                };
                counts.merge(plant.roll(random), 1, Integer::sum);
            }
            for (int i = 0; i < expected.length; i++) {
                test.assertValueEqual(counts.getOrDefault(plant.outputs().get(i).item(), 0).intValue(), expected[i], "Weight for " + plant.outputs().get(i).item());
            }
        }
        test.succeed();
    }

    static void round(GameTestHelper test, boolean master, boolean boosted) {
        var level = test.getLevel();
        var pos = new BlockPos(5, 1, 4);
        var player = new MenuPlayer(level, "Round" + master + boosted);
        place(test, player, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        place(test, player, pos, new ItemStack(ColoniesContent.FARM_ITEM.get()));
        var farm = FacilityBlock.find(level, test.absolutePos(pos), test.getBlockState(pos));
        var farmer = recruit(test, player, STATUE);
        var skill = ClockworkColonies.id("farm");
        if (master) {
            for (int i = 0; i < 1500; i++) farmer.gainExperience(level, skill);
        }
        farm.inventory().setItem(0, new ItemStack(Items.CARROT));
        stockGrowerTool(farm);
        if (boosted) farm.inventory().setItem(1, new ItemStack(Items.BONE_MEAL, 2));
        farmer.snapTo(Vec3.atBottomCenterOf(ProducerWork.entrance(farm)));
        test.assertTrue(ColoniesData.get(level).assign(farm, farmer.getUUID()), "Farmer assigned");
        long[] first = {0};
        int duration = boosted ? (master ? 120 : 150) : (master ? 210 : 270);
        test.startSequence().thenWaitUntil(() -> test.assertValueEqual(farm.experience(), 1L, "First harvest"))
                .thenExecute(() -> first[0] = level.getGameTime())
                .thenWaitUntil(() -> test.assertValueEqual(farm.experience(), 2L, "Second harvest"))
                .thenExecute(() -> {
                    test.assertValueEqual(level.getGameTime() - first[0], (long) duration, "Actual ticks between harvests");
                    test.assertValueEqual(farm.boostRemaining(), boosted ? 600 - 2 * duration : 0, "Growth and harvest use active time");
                }).thenSucceed();
    }
}
