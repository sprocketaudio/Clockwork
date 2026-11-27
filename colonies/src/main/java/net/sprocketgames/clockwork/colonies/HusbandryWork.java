package net.sprocketgames.clockwork.colonies;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import org.jspecify.annotations.Nullable;

public final class HusbandryWork {
    public static final int FIRST_ANIMAL = 0;
    public static final int SECOND_ANIMAL = 1;
    public static final int FEED = 2;
    static final int WORK_TICKS = 100;

    private HusbandryWork() {}

    public static @Nullable AnimalData animal(ColoniesData.Facility facility, int slot) {
        if (slot == SECOND_ANIMAL && facility.level() < 3) {
            return null;
        }
        var stack = facility.inventory().getItem(slot);
        return stack.is(CoreContent.MINIATURE_ANIMAL_ITEM.get()) ? AnimalData.read(stack) : null;
    }

    static boolean accepts(@Nullable ServerLevel level, int slot, ItemStack stack) {
        if (slot == FEED) {
            return stack.is(ColoniesContent.ANIMAL_FEED.get());
        }
        var animal = stack.is(CoreContent.MINIATURE_ANIMAL_ITEM.get()) ? AnimalData.read(stack) : null;
        return animal != null && (level == null || HusbandryCatalog.at(level).supports(animal));
    }

    static List<WorkplaceView.Output> outputs(HusbandryCatalog catalog, ColoniesData.Facility facility) {
        return catalog.pool(animal(facility, FIRST_ANIMAL), animal(facility, SECOND_ANIMAL)).keySet()
                .stream().map(item -> new WorkplaceView.Output(item, true)).toList();
    }

    static @Nullable Item nextItem(ServerLevel level, ColoniesData.Facility workplace) {
        var catalog = HusbandryCatalog.at(level);
        var pool = catalog.pool(animal(workplace, FIRST_ANIMAL), animal(workplace, SECOND_ANIMAL));
        if (pool.isEmpty()) return null;

        var focus = workplace.progress().nextFocus();
        var item = focus == null ? workplace.pendingMixedOutput() : focus;
        return item != null && pool.containsKey(item) ? item : HusbandryCatalog.choose(pool, level.getRandom());
    }

    static ProducerWork.Result produce(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                       ColoniesData.Facility workplace) {
        workplace.outputs(level);
        var item = nextItem(level, workplace);
        if (item == null) return ProducerWork.Result.BLOCKED;

        var skill = workplace.kind().skillId();
        if (!data.storeGoods(level, worker.getUUID(), workplace, new ItemStack(item), worker.workYield(level, skill))) {
            if (workplace.progress().nextFocus() == null) {
                workplace.setPendingMixedOutput(item);
            }
            return ProducerWork.Result.CARGO_FULL;
        }
        workplace.setPendingMixedOutput(null);
        return ProducerWork.Result.PRODUCED;
    }
}
