package net.sprocketgames.clockwork.core.oxidation;

import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.DataMapHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class WaterBottleOxidation {
    private WaterBottleOxidation() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useOnBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        ItemStack bottle = event.getItemStack();
        if (player.isSpectator() || event.getUseItem().isFalse() || event.getUseBlock().isFalse() || !isWaterBottle(bottle)
                || player.getCooldowns().isOnCooldown(bottle)) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockState state = event.getLevel().getBlockState(pos);
        if (DataMapHooks.getBlockUnwaxed(state.getBlock()) != null) {
            return;
        }

        Block nextStage = WeatheringCopper.getNext(state.getBlock()).orElse(null);
        if (nextStage == null || (!player.getAbilities().mayBuild
                && !bottle.canPlaceOnBlockInAdventureMode(new BlockInWorld(event.getLevel(), pos, false)))) {
            return;
        }

        event.setCanceled(true);
        // Consume the client action without predicting a block or inventory change.
        event.setCancellationResult(InteractionResult.CONSUME);
        if (event.getLevel() instanceof ServerLevel level) {
            BlockState updatedState = nextStage.withPropertiesOf(state);
            // Vanilla's neighbor updates propagate this change across doors and double chests.
            if (level.setBlock(pos, updatedState, Block.UPDATE_ALL_IMMEDIATE)) {
                level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, updatedState));
                emptyBottle(player, event.getHand(), bottle);
                level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.0F, 1.0F);
                event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useOnGolem(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        ItemStack bottle = event.getItemStack();
        if (!(event.getTarget() instanceof CopperGolem golem) || (golem.getType() != EntityType.COPPER_GOLEM && !(golem instanceof MiniatureGolem)) || !golem.isAlive()
                || player.isSpectator() || !isWaterBottle(bottle) || player.getCooldowns().isOnCooldown(bottle)) {
            return;
        }

        // Waxing is stored on the server. End the click on both sides before the other hand can try it.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if (event.getLevel() instanceof ServerLevel level && golem.nextWeatheringTick != CopperGolem.IGNORE_WEATHERING_TICK) {
            if (golem instanceof MiniatureGolem miniature && !miniature.mayService(level, player, event.getHand())) return;
            WeatherState weather = golem.getWeatherState();
            if (weather != WeatherState.OXIDIZED) {
                golem.setWeatherState(weather.next());
                level.gameEvent(GameEvent.ENTITY_INTERACT, golem.position(), GameEvent.Context.of(player));
                emptyBottle(player, event.getHand(), bottle);
                level.playSound(null, golem, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.0F, 1.0F);
                event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
            }
        }
    }

    public static boolean isWaterBottle(ItemStack stack) {
        return stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER);
    }

    private static void emptyBottle(Player player, InteractionHand hand, ItemStack bottle) {
        if (!player.hasInfiniteMaterials()) {
            player.setItemInHand(hand, ItemUtils.createFilledResult(bottle, player, new ItemStack(Items.GLASS_BOTTLE)));
        }
    }
}
