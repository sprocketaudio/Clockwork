package net.sprocketgames.clockwork.colonies;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import org.jspecify.annotations.Nullable;

final class GrowerWork {
    static final int STEP_TICKS = 30;
    static final int RIPE = Planting.GROWTH_STEPS;

    private GrowerWork() {
    }

    static ProducerWork.Result advance(ServerLevel level, MiniatureGolem worker, ColoniesData data, ColoniesData.Facility workplace, int extraSteps) {
        var kind = workplace.kind();
        var tool = workplace.inventory().getItem(kind.growerToolSlot());
        var catalog = MineCatalog.get(level.getServer());
        if (!kind.acceptsGrowerTool(tool) || (planting(catalog, workplace, 0) == null && planting(catalog, workplace, 1) == null)) {
            return ProducerWork.Result.BLOCKED;
        }
        if (workplace.growth() < RIPE) {
            workplace.setGrowth(Math.min(RIPE, workplace.growth() + 1 + extraSteps));
            FacilityMarker.sync(level, workplace);
            return ProducerWork.Result.GROWING;
        }
        var item = nextItem(level, workplace);
        if (item == null) return ProducerWork.Result.BLOCKED;
        var focus = workplace.progress().nextFocus();
        var output = new ItemStack(item);
        if (!data.storeGoods(level, worker.getUUID(), workplace, output, worker.workYield(level, workplace.kind().skillId()))) {
            if (focus == null) workplace.setPendingMixedOutput(item);
            return ProducerWork.Result.CARGO_FULL;
        }
        if (focus == null) {
            workplace.setNextOutput((workplace.nextOutput() + 1) % 2);
        }
        workplace.setPendingMixedOutput(null);
        return ProducerWork.Result.PRODUCED;
    }

    static @Nullable Item nextItem(ServerLevel level, ColoniesData.Facility workplace) {
        var catalog = MineCatalog.get(level.getServer());
        workplace.options(catalog);
        var first = planting(catalog, workplace, 0);
        var second = planting(catalog, workplace, 1);
        var chosen = first == null || (second != null && workplace.nextOutput() % 2 != 0) ? second : first;
        var focus = workplace.progress().nextFocus();
        if (chosen == null) return null;
        var item = focus;
        if (item == null) {
            var pending = workplace.pendingMixedOutput();
            item = pending != null && chosen.outputs().stream().anyMatch(output -> output.item() == pending)
                    ? pending : chosen.roll(level.getRandom());
        }
        return item;
    }

    static void startGrowth(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility workplace) {
        int headStart = worker.workBonus(level, workplace.kind().skillId(), GolemBonus.GROWTH_START);
        if (workplace.growth() != headStart) {
            workplace.setGrowth(headStart);
            FacilityMarker.sync(level, workplace);
        }
    }

    static void plantingChanged(ServerLevel level, ColoniesData.Facility workplace) {
        workplace.options(MineCatalog.get(level.getServer()));
        workplace.setGrowth(0);
        workplace.setNextOutput(0);
        workplace.setPendingMixedOutput(null);
        FacilityMarker.sync(level, workplace);
    }

    static Item plantingInput(ColoniesData.Facility workplace, int input) {
        if (input == 1 && workplace.level() < 2) {
            return Items.AIR;
        }
        int slot = input == 0 ? 0 : workplace.kind().secondPlantingSlot();
        return workplace.inventory().getItem(slot).getItem();
    }

    static @Nullable Planting planting(MineCatalog catalog, ColoniesData.Facility workplace, int input) {
        return catalog.planting(workplace.kind(), plantingInput(workplace, input));
    }

    static List<WorkplaceView.Output> options(ColoniesData.Facility workplace, MineCatalog catalog) {
        var kind = workplace.kind();
        boolean hasTool = kind.acceptsGrowerTool(workplace.inventory().getItem(kind.growerToolSlot()));
        var required = hasTool ? Optional.<Item>empty() : Optional.of(kind == FacilityKind.FARM ? Items.WOODEN_HOE : Items.WOODEN_AXE);
        return Stream.of(planting(catalog, workplace, 0), planting(catalog, workplace, 1)).filter(Objects::nonNull)
                .flatMap(plant -> plant.outputs().stream()).map(Planting.Output::item).distinct()
                .map(item -> new WorkplaceView.Output(item, hasTool, 1, required)).toList();
    }
}
