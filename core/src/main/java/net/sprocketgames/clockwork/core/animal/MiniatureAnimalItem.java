package net.sprocketgames.clockwork.core.animal;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;

public final class MiniatureAnimalItem extends BlockItem {
    public MiniatureAnimalItem(MiniatureAnimalBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        var result = super.place(context);
        if (result.consumesAction() && context.getLevel() instanceof ServerLevel && context.getPlayer() != null
                && context.getPlayer().hasInfiniteMaterials()) {
            context.getPlayer().setItemInHand(context.getHand(), ItemStack.EMPTY);
        }
        return result;
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var animal = AnimalData.read(context.getItemInHand());
        if (animal == null || !super.placeBlock(context, state)) {
            return false;
        }
        if (context.getLevel() instanceof ServerLevel level && level.getBlockEntity(context.getClickedPos()) instanceof MiniatureAnimalMarker marker) {
            marker.setAnimal(animal);
        }
        return true;
    }

    @Override
    public Component getName(ItemStack stack) {
        var animal = AnimalData.read(stack);
        return animal == null ? super.getName(stack)
                : Component.translatable("clockwork_core.animal.miniature", animal.speciesName());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        var animal = AnimalData.read(stack);
        if (animal != null) {
            CageItem.animalTooltip(animal, tooltip);
        }
    }
}
