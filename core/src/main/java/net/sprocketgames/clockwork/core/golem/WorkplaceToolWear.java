package net.sprocketgames.clockwork.core.golem;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class WorkplaceToolWear {
    public static final int CYCLES_PER_WEAR = 5;
    private static final String CYCLES = "clockwork_core:workplace_tool_cycles";

    private WorkplaceToolWear() {
    }

    public static int cyclesUntilWear(ItemStack tool) {
        var data = tool.get(DataComponents.CUSTOM_DATA);
        int completed = data == null ? 0 : data.copyTag().getIntOr(CYCLES, 0);
        return CYCLES_PER_WEAR - Math.clamp(completed, 0, CYCLES_PER_WEAR - 1);
    }

    public static void completedCycle(ServerLevel level, MiniatureGolem worker, ItemStack tool) {
        int remaining = cyclesUntilWear(tool) - 1;
        if (remaining > 0) {
            CustomData.update(DataComponents.CUSTOM_DATA, tool, tag -> tag.putInt(CYCLES, CYCLES_PER_WEAR - remaining));
            return;
        }

        CustomData.update(DataComponents.CUSTOM_DATA, tool, tag -> tag.remove(CYCLES));
        int saving = worker.mechanicalTrait(level).bonus(GolemBonus.TOOL_SAVING);
        if (saving == 0 || level.getRandom().nextInt(100) >= saving) {
            tool.hurtAndBreak(1, level, worker, broken -> {});
        }
    }
}
