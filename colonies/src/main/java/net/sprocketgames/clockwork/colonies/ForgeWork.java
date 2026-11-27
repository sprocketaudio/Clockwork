package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.Tags;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import org.jspecify.annotations.Nullable;

import static net.sprocketgames.clockwork.colonies.ForgeCatalog.*;

final class ForgeWork {
    private ForgeWork() {}

    static boolean accepts(ServerLevel level, int slot, ItemStack stack) {
        return switch (slot) {
            case FUEL_SLOT -> ForgeCatalog.fuelTicks(level, stack) > 0;
            case BLAZE_SLOT -> stack.is(Items.BLAZE_POWDER);
            default -> ForgeCatalog.resolve(level, stack).isPresent();
        };
    }

    static int skillSpeed(int skillLevel) {
        return (skillLevel - 1) * 10;
    }

    static List<Operation> operations(ServerLevel level, ColoniesData.Facility facility) {
        var inventory = facility.inventory();
        var operations = new ArrayList<Operation>(facility.level());
        for (int slot = FIRST_INPUT; slot < FIRST_INPUT + facility.level(); slot++) {
            var input = inventory.getItem(slot);
            var process = ForgeCatalog.resolve(level, input).orElse(null);
            if (process != null) {
                var output = process.output();
                if (process.scalesWithLevel()) {
                    output = output.copyWithCount(Math.min(output.getMaxStackSize(), output.getCount() * facility.level()));
                }
                operations.add(new Operation(slot, process.recipe().identifier(), input.copyWithCount(1), output, process.cookingTicks()));
            }
        }
        return List.copyOf(operations);
    }

    static @Nullable Plan plan(ServerLevel level, ColoniesData.Facility facility) {
        var operations = operations(level, facility);
        if (operations.isEmpty()) {
            return null;
        }
        long cost = operations.stream().mapToLong(Operation::ticks).sum();
        long shortage = Math.max(0, cost - facility.forgeHeat());
        var fuel = facility.inventory().getItem(FUEL_SLOT);
        int fuelTicks = ForgeCatalog.fuelTicks(level, fuel);
        if (shortage > (long) fuel.getCount() * fuelTicks) {
            return null;
        }
        int fuelCount = shortage == 0 ? 0 : (int) Math.ceilDiv(shortage, fuelTicks);
        int remainingHeat = (int) (facility.forgeHeat() + (long) fuelCount * fuelTicks - cost);
        boolean boosted = facility.inventory().getItem(BLAZE_SLOT).is(Items.BLAZE_POWDER);
        long requiredWork = operations.stream().mapToInt(Operation::ticks).max().orElseThrow() * 10_000L;
        return new Plan(operations, requiredWork, fuelCount, remainingHeat, boosted);
    }

    static SupplyLevels supplyLevels(ServerLevel level, ColoniesData.Facility facility) {
        var inventory = facility.inventory();
        int materials = 0;
        long materialHeat = 0;
        for (int slot = FIRST_INPUT; slot < FIRST_INPUT + facility.level(); slot++) {
            var input = inventory.getItem(slot);
            var process = ForgeCatalog.resolve(level, input).orElse(null);
            if (process != null) {
                materials += input.getCount();
                materialHeat += (long) input.getCount() * process.cookingTicks();
            }
        }
        var fuel = inventory.getItem(FUEL_SLOT);
        long fuelHeat = (long) fuel.getCount() * ForgeCatalog.fuelTicks(level, fuel);
        return new SupplyLevels(materials, fuel.getCount(), facility.forgeHeat() + fuelHeat - materialHeat);
    }

    record SupplyLevels(int materials, int fuel, long spareHeat) {}

    static List<WorkplaceView.Output> outputs(ServerLevel level, ColoniesData.Facility facility) {
        var totals = new LinkedHashMap<Item, Integer>();
        for (var operation : operations(level, facility)) {
            totals.merge(operation.output().getItem(), operation.output().getCount(), Integer::sum);
        }
        var options = new java.util.LinkedHashSet<>(ForgeCatalog.outputs(level));
        options.addAll(totals.keySet());
        // Keep selected outputs visible so a player can clear them after a data pack changes.
        options.addAll(facility.focuses());
        return options.stream().map(item -> new WorkplaceView.Output(item, true, totals.getOrDefault(item, 1))).toList();
    }

    static ProducerWork.Result advance(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                       ColoniesData.Facility facility, Plan plan) {
        var previous = facility.forgeProgress();
        long completed = plan.matches(previous) ? previous.completed() : 0;
        var skill = facility.kind().skillId();
        int skillLevel = ProfessionSkill.level(worker.professionExperience(level, skill));
        int rate = 100 + skillSpeed(skillLevel);
        if (plan.boosted()) rate += ProductionBoost.settings(level).blazePowderSpeedPercent();
        long required = plan.requiredWork();
        long work = Math.round(rate * 100 * MaintenanceSettings.speedMultiplier(worker.lubrication(level)));
        completed = Math.min(required, completed + work);
        facility.setForgeProgress(new Progress(plan.operations(), plan.boosted(), completed));
        if (completed < required) {
            return ProducerWork.Result.GROWING;
        }
        // Stock and recipes can change while the worker is cooking. Revalidate before committing anything.
        var current = plan(level, facility);
        if (current == null || !current.matches(facility.forgeProgress())) {
            return ProducerWork.Result.BLOCKED;
        }
        var outputs = current.operations().stream().map(Operation::output).toList();
        if (!data.storeGoods(level, worker.getUUID(), facility, outputs, null)) {
            return ProducerWork.Result.CARGO_FULL;
        }
        var inventory = facility.inventory();
        for (var operation : current.operations()) {
            inventory.removeItem(operation.slot(), 1);
        }
        int saving = worker.workBonus(level, skill, GolemBonus.FUEL_SAVING);
        if (saving == 0 || level.getRandom().nextInt(100) >= saving) {
            if (current.fuelCount() > 0) {
                inventory.removeItem(FUEL_SLOT, current.fuelCount());
            }
            facility.setForgeHeat(current.remainingHeat());
        }
        if (current.boosted()) {
            inventory.removeItem(BLAZE_SLOT, 1);
        }
        facility.setForgeProgress(null);
        data.markForgeOutput(level, facility);
        if (outputs.stream().anyMatch(output -> output.is(Tags.Items.INGOTS))) {
            ColonyAchievements.forgedInCopper(level, facility.settlement());
        }
        return ProducerWork.Result.PRODUCED;
    }

    record Plan(List<Operation> operations, long requiredWork, int fuelCount, int remainingHeat, boolean boosted) {
        boolean matches(@Nullable Progress previous) {
            if (previous == null || boosted != previous.boosted() || operations.size() != previous.operations().size()) {
                return false;
            }
            if (operations == previous.operations()) {
                return true;
            }
            for (int index = 0; index < operations.size(); index++) {
                if (!operations.get(index).matches(previous.operations().get(index))) {
                    return false;
                }
            }
            return true;
        }
    }

    record Operation(int slot, Identifier recipe, ItemStack input, ItemStack output, int ticks) {
        private static final Codec<Operation> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(FIRST_INPUT, BLAZE_SLOT - 1).fieldOf("slot").forGetter(Operation::slot),
                Identifier.CODEC.fieldOf("recipe").forGetter(Operation::recipe),
                ItemStack.CODEC.fieldOf("input").forGetter(Operation::input),
                ItemStack.CODEC.fieldOf("output").forGetter(Operation::output),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("ticks").forGetter(Operation::ticks)
        ).apply(instance, Operation::new));

        boolean matches(Operation other) {
            return slot == other.slot && ticks == other.ticks && recipe.equals(other.recipe)
                    && ItemStack.matches(input, other.input) && ItemStack.matches(output, other.output);
        }
    }

    record Progress(List<Operation> operations, boolean boosted, long completed) {
        private static final Codec<Progress> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Operation.CODEC.listOf(1, INPUT_SLOTS).fieldOf("operations").forGetter(Progress::operations),
                Codec.BOOL.fieldOf("boosted").forGetter(Progress::boosted),
                Codec.LONG.validate(value -> value >= 0 && value <= Integer.MAX_VALUE * 10_000L
                        ? DataResult.success(value) : DataResult.error(() -> "Forge work is out of range"))
                        .fieldOf("completed").forGetter(Progress::completed)
        ).apply(instance, Progress::new));
    }

    record State(int heat, Optional<Progress> progress, boolean haulerSupplied) {
        static final State EMPTY = new State(0, Optional.empty(), false);
        static final MapCodec<State> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("forge_heat", 0).forGetter(State::heat),
                Progress.CODEC.optionalFieldOf("forge_progress").forGetter(State::progress),
                Codec.BOOL.optionalFieldOf("forge_hauler_supplied", false).forGetter(State::haulerSupplied)
        ).apply(instance, State::new));
    }
}
