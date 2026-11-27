package net.sprocketgames.clockwork.core.animal;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.building.ClaimAccess;

public final class CageItem extends Item {
    public CageItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (AnimalData.read(stack) != null || !(target instanceof Animal animal) || !AnimalData.canCapture(animal)) {
            return InteractionResult.PASS;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return InteractionResult.CONSUME;
        }
        if (!ClaimAccess.canEdit(level, player, hand, animal.blockPosition())) {
            return InteractionResult.FAIL;
        }
        var data = AnimalData.capture(animal);
        player.setItemInHand(hand, data.store(new ItemStack(CoreContent.CAGE.get())));
        animal.discard();
        if (player instanceof ServerPlayer actor) {
            StatusMessage.show(actor, Component.translatable("clockwork_core.animal.captured", data.speciesName()));
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public Component getName(ItemStack stack) {
        var animal = AnimalData.read(stack);
        return animal == null ? super.getName(stack)
                : Component.translatable("clockwork_core.animal.occupied_cage", animal.speciesName());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        var animal = AnimalData.read(stack);
        if (animal == null) {
            tooltip.accept(Component.translatable("clockwork_core.animal.cage_capture").withStyle(ChatFormatting.GRAY));
        } else {
            animalTooltip(animal, tooltip);
            tooltip.accept(Component.translatable("clockwork_core.animal.cage_shrink").withStyle(ChatFormatting.GRAY));
        }
    }

    static void animalTooltip(AnimalData animal, Consumer<Component> tooltip) {
        animal.name().ifPresent(tooltip);
        animal.variantName().ifPresent(tooltip);
    }
}
