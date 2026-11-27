package net.sprocketgames.clockwork.core.golem;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

public final class ShrinkingMachineItem extends BlockItem {
    public ShrinkingMachineItem(ShrinkingMachineBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("clockwork_core.shrinking_machine.summary").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("clockwork_core.shrinking_machine.use").withStyle(ChatFormatting.GRAY));
    }
}
