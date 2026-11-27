package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public record Planting(Item input, Appearance appearance, List<Output> outputs) {
    public static final int GROWTH_STEPS = 8;
    static final Appearance WILD_WHEAT = new Appearance(Blocks.WHEAT, Optional.empty());
    static final Appearance WILD_OAK = new Appearance(Blocks.OAK_SAPLING,
            Optional.of(new Tree(Blocks.OAK_LOG, Blocks.OAK_LEAVES)));

    static final Codec<Planting> CODEC = RecordCodecBuilder.<Planting>create(instance -> instance.group(
            BuiltInRegistries.ITEM.byNameCodec().fieldOf("input").forGetter(Planting::input),
            BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("plant")
                    .forGetter(planting -> Optional.of(planting.appearance.plant())),
            Tree.CODEC.optionalFieldOf("tree").forGetter(planting -> planting.appearance.tree()),
            Output.CODEC.listOf(1, 64).fieldOf("outputs").forGetter(Planting::outputs)
    ).apply(instance, (input, plant, tree, outputs) ->
            new Planting(input, new Appearance(plant.orElseGet(() -> Block.byItem(input)), tree), outputs))).validate(planting -> {
        if (planting.input == Items.AIR || planting.input == Items.BONE_MEAL) {
            return DataResult.error(() -> "Planting input must be an item other than bone meal");
        }
        if (planting.appearance.plant().defaultBlockState().isAir()) {
            return DataResult.error(() -> "Set 'plant' to the crop or sapling block when the input has no visible block");
        }
        if (planting.outputs.stream().map(Output::item).distinct().count() != planting.outputs.size()) {
            return DataResult.error(() -> "Planting outputs must have distinct items");
        }
        return DataResult.success(planting);
    });

    public Item roll(RandomSource random) {
        int roll = random.nextInt(outputs.stream().mapToInt(Output::weight).sum());
        for (var output : outputs) {
            roll -= output.weight;
            if (roll < 0) return output.item;
        }
        throw new IllegalStateException("Invalid planting weights");
    }

    public record Output(Item item, int weight) {
        private static final Codec<Output> CODEC = RecordCodecBuilder.<Output>create(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Output::item),
                Codec.intRange(1, 10000).optionalFieldOf("weight", 1).forGetter(Output::weight)
        ).apply(instance, Output::new)).validate(output -> output.item == Items.AIR
                ? DataResult.error(() -> "Planting output must be an item") : DataResult.success(output));
    }

    public record Appearance(Block plant, Optional<Tree> tree) {
        public FacilityKind workplace() {
            return tree.isPresent() ? FacilityKind.LUMBERYARD : FacilityKind.FARM;
        }
    }

    public record Tree(Block log, Block leaves) {
        private static final Codec<Tree> CODEC = RecordCodecBuilder.<Tree>create(instance -> instance.group(
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("log").forGetter(Tree::log),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("leaves").forGetter(Tree::leaves)
        ).apply(instance, Tree::new)).validate(tree -> tree.log == Blocks.AIR || tree.leaves == Blocks.AIR
                ? DataResult.error(() -> "Tree log and leaves must be visible blocks") : DataResult.success(tree));
    }
}
