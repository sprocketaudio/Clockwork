package net.sprocketgames.clockwork.core;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

public final class WorkplaceUpgradeKit extends Item implements net.sprocketgames.clockwork.core.building.DiscoverySalvage.ConstructionOnly {
    public final int targetLevel;

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("clockwork_core.building_upgrade.summary",
                targetLevel - 1, targetLevel).withStyle(ChatFormatting.GRAY));
    }

    public WorkplaceUpgradeKit(Properties properties, int targetLevel) {
        super(properties);
        this.targetLevel = targetLevel;
    }
}
