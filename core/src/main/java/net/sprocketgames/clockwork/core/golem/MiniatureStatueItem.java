package net.sprocketgames.clockwork.core.golem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.state.BlockState;

public final class MiniatureStatueItem extends BlockItem {
    public MiniatureStatueItem(MiniatureStatueBlock block, Properties properties) {
        super(block, properties);
    }

    public static Pose pose(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
                .read("pose", Pose.CODEC).orElse(Pose.STANDING);
    }

    public static WeatherState finish(ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.read("finish", WeatherState.CODEC).or(() -> tag.getCompoundOrEmpty("body")
                .read("weather_state", WeatherState.CODEC)).orElse(WeatherState.OXIDIZED);
    }

    static CompoundTag appearanceTag(boolean waxed, WeatherState finish, Pose pose) {
        var tag = new CompoundTag();
        if (waxed) tag.putBoolean("waxed", true);
        tag.store("pose", Pose.CODEC, pose);
        if (finish != WeatherState.OXIDIZED) tag.store("finish", WeatherState.CODEC, finish);
        return tag;
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var stack = context.getItemInHand();
        var identity = StatueIdentity.read(stack);
        boolean creative = context.getPlayer() != null && context.getPlayer().isCreative();
        if (identity == null && !creative) {
            return false;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return super.placeBlock(context, state);
        }
        var records = GolemRecords.get(level);
        var entry = identity == null ? null : records.find(identity.id(), identity.token(), GolemRecords.Form.PORTABLE);
        // Creative keeps the stack after placement. A spent identity can only provide appearance for a fresh statue.
        if (entry == null && !creative) {
            return false;
        }
        if (!super.placeBlock(context, state)
                || !(level.getBlockEntity(context.getClickedPos()) instanceof MiniatureStatueData data)) {
            return false;
        }

        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (entry == null) {
            data.prepareCreativePlacement(level, tag.getBooleanOr("waxed", false), finish(stack));
        } else {
            tag.getCompound("body").ifPresent(data::setSnapshot);
            data.set(entry, stack.get(DataComponents.CUSTOM_NAME), identity.waxed(), finish(stack));
        }
        return true;
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player, ItemStack stack, BlockState state) {
        // The validated placement path above owns the statue's identity and saved body.
        return false;
    }
}
