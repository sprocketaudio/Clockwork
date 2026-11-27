package net.sprocketgames.clockwork.colonies;

import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class MinerWork {
    private static final List<Item> STANDARD_PICKAXES = List.of(Items.WOODEN_PICKAXE, Items.GOLDEN_PICKAXE,
            Items.STONE_PICKAXE, Items.COPPER_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
    private MinerWork() {
    }

    static ProducerWork.Result produce(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                       ColoniesData.Facility workplace) {
        ItemStack tool = workplace.inventory().getItem(0);
        if (!tool.is(ItemTags.PICKAXES)) {
            return ProducerWork.Result.BLOCKED;
        }
        var catalog = MineCatalog.get(level.getServer());
        workplace.options(catalog);
        boolean mine = workplace.kind() == FacilityKind.MINE;
        var focus = workplace.progress().nextFocus();
        var quarryOutputs = catalog.quarry();
        int quarryIndex = mine ? -1 : quarryIndex(quarryOutputs, workplace.nextOutput(), tool, focus);
        var item = mine ? nextMineItem(level, workplace, catalog, tool, focus)
                : quarryIndex < 0 ? null : quarryOutputs.get(quarryIndex).item();
        if (item == null) {
            return ProducerWork.Result.BLOCKED;
        }
        var output = new ItemStack(item);
        if (!data.storeGoods(level, worker.getUUID(), workplace, output, worker.workYield(level, workplace.kind().skillId()))) {
            if (mine && focus == null) {
                workplace.setPendingMixedOutput(item);
            }
            return ProducerWork.Result.CARGO_FULL;
        }
        workplace.setPendingMixedOutput(null);
        worker.swing(InteractionHand.MAIN_HAND);
        if (quarryIndex >= 0) {
            if (focus == null) {
                workplace.setNextOutput((quarryIndex + 1) % quarryOutputs.size());
            }
            quarryDust(level, workplace, quarryOutputs.get(quarryIndex).source());
        }
        return ProducerWork.Result.PRODUCED;
    }

    static @Nullable Item nextItem(ServerLevel level, ColoniesData.Facility workplace) {
        var catalog = MineCatalog.get(level.getServer());
        workplace.options(catalog);
        var tool = workplace.inventory().getItem(0);
        var focus = workplace.progress().nextFocus();
        if (workplace.kind() == FacilityKind.QUARRY) {
            int index = quarryIndex(catalog.quarry(), workplace.nextOutput(), tool, focus);
            return index < 0 ? null : catalog.quarry().get(index).item();
        }
        return nextMineItem(level, workplace, catalog, tool, focus);
    }

    private static @Nullable Item nextMineItem(ServerLevel level, ColoniesData.Facility workplace, MineCatalog catalog,
                                               ItemStack tool, @Nullable Item focus) {
        if (focus != null) return focus;
        var pool = workplace.mineMaterials(catalog);
        var pending = workplace.pendingMixedOutput();
        return pending != null && pool.stream().anyMatch(material -> material.item() == pending && material.canHarvest(tool))
                ? pending : MineSettings.chooseMixed(pool, tool, level.getRandom());
    }

    static boolean acceptsReplacement(ServerLevel level, ColoniesData.Facility workplace, ItemStack tool) {
        if (!tool.is(ItemTags.PICKAXES)) return false;
        var catalog = MineCatalog.get(level.getServer());
        workplace.options(catalog);
        var focuses = workplace.focuses();
        if (workplace.kind() == FacilityKind.MINE) {
            var pool = workplace.mineMaterials(catalog);
            return focuses.isEmpty() ? pool.stream().anyMatch(material -> material.canHarvest(tool))
                    : focuses.stream().allMatch(item -> pool.stream().anyMatch(material ->
                            material.item() == item && material.canHarvest(tool)));
        }
        var pool = catalog.quarry();
        return focuses.isEmpty() ? pool.stream().anyMatch(material -> material.canHarvest(tool))
                : focuses.stream().allMatch(item -> pool.stream().anyMatch(material ->
                        material.item() == item && material.canHarvest(tool)));
    }

    static List<WorkplaceView.Output> options(ColoniesData.Facility workplace, MineCatalog catalog) {
        var tool = workplace.inventory().getItem(0);
        if (workplace.kind() == FacilityKind.MINE) {
            return workplace.mineMaterials(catalog).stream()
                    .map(material -> toolOption(material.item(), tool, material::canHarvest)).toList();
        }
        return catalog.quarry().stream().map(output -> toolOption(output.item(), tool, output::canHarvest)).toList();
    }

    private static WorkplaceView.Output toolOption(Item item, ItemStack tool, Predicate<ItemStack> canHarvest) {
        if (tool.is(ItemTags.PICKAXES) && canHarvest.test(tool)) {
            return new WorkplaceView.Output(item, true);
        }
        var required = STANDARD_PICKAXES.stream().filter(pickaxe -> canHarvest.test(pickaxe.getDefaultInstance())).findFirst();
        return new WorkplaceView.Output(item, false, 1, required);
    }

    private static int quarryIndex(List<MineCatalog.QuarryOutput> outputs, int start, ItemStack tool, @Nullable Item focus) {
        if (!tool.is(ItemTags.PICKAXES)) return -1;
        for (int attempt = 0; attempt < outputs.size(); attempt++) {
            int index = (int) Math.floorMod((long) start + attempt, outputs.size());
            var output = outputs.get(index);
            if ((focus == null || focus == output.item()) && output.canHarvest(tool)) {
                return index;
            }
        }
        return -1;
    }

    private static void quarryDust(ServerLevel level, ColoniesData.Facility workplace, Block source) {
        BlockPos worksite = entrance(workplace).relative(workplace.plot().facing().getOpposite(), 2);
        Vec3 dust = Vec3.atBottomCenterOf(worksite).add(0, 0.25, 0);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, source.defaultBlockState()),
                dust.x, dust.y, dust.z, 5, 0.16, 0.06, 0.16, 0.03);
    }

    public static BlockPos entrance(ColoniesData.Facility facility) {
        return ProducerWork.entrance(facility);
    }

}
