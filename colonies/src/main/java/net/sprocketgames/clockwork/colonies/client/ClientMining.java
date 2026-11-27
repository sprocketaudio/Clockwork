package net.sprocketgames.clockwork.colonies.client;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.compat.ColoniesJei;

@EventBusSubscriber(modid = ClockworkColonies.MOD_ID, value = Dist.CLIENT)
final class ClientMining {
    private ClientMining() {
    }

    static void update(MineCatalog.Sync catalog) {
        MineCatalog.ClientSources.update(catalog);
        if (ModList.get().isLoaded("jei")) {
            ColoniesJei.updateRecipes();
        }
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        update(new MineCatalog.Sync(List.of(), List.of(), List.of()));
    }

    @SubscribeEvent
    static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var outputs = MineCatalog.ClientSources.outputs(stack.getItem());
        if (!outputs.isEmpty()) {
            event.getToolTip().add(Component.translatable("clockwork_colonies.machinery.enables").withStyle(ChatFormatting.GRAY));
            for (var item : outputs) {
                event.getToolTip().add(new ItemStack(item).getHoverName().copy().withStyle(ChatFormatting.DARK_AQUA));
            }
        } else if (stack.is(ColoniesContent.ROTARY_BORER.get()) || stack.is(ColoniesContent.PERCUSSION_DRILL.get())
                || stack.is(ColoniesContent.PRECISION_CORE_DRILL.get())) {
            event.getToolTip().add(Component.translatable("clockwork_colonies.machinery.install").withStyle(ChatFormatting.GRAY));
        } else if (stack.is(ColoniesContent.GEAR_ASSEMBLY.get()) || stack.is(ColoniesContent.REINFORCED_HOUSING.get())
                || stack.is(ColoniesContent.DRIVE_SHAFT.get()) || stack.is(ColoniesContent.MECHANICAL_PISTON.get())) {
            event.getToolTip().add(Component.translatable("clockwork_colonies.machinery.part").withStyle(ChatFormatting.GRAY));
        }
        boolean gears = stack.is(ColoniesContent.GEAR_ASSEMBLY.get());
        if (gears || stack.is(ColoniesContent.LUBRICANT.get())) {
            event.getToolTip().add(Component.translatable(gears ? "clockwork_colonies.repair.gears_item"
                    : "clockwork_colonies.repair.lubricant_help").withStyle(ChatFormatting.GRAY));
            event.getToolTip().add(Component.translatable("clockwork_colonies.repair.use_supply").withStyle(ChatFormatting.GRAY));
        }
    }
}
