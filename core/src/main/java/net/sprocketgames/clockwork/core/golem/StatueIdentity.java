package net.sprocketgames.clockwork.core.golem;

import net.sprocketgames.clockwork.core.CoreContent;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import org.jspecify.annotations.Nullable;

record StatueIdentity(UUID id, UUID token, boolean waxed) {
    static @Nullable StatueIdentity read(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        var tag = data.copyTag();
        var id = tag.read("golem", UUIDUtil.CODEC).orElse(null);
        var token = tag.read("token", UUIDUtil.CODEC).orElse(null);
        return id == null || token == null ? null : new StatueIdentity(id, token, tag.getBooleanOr("waxed", false));
    }

    static ItemStack item(GolemRecords.Entry entry, @Nullable Component name, boolean waxed) {
        return item(entry, name, waxed, WeatherState.OXIDIZED, Pose.STANDING);
    }

    static ItemStack item(GolemRecords.Entry entry, @Nullable Component name, boolean waxed, WeatherState finish, Pose pose) {
        var stack = new ItemStack(CoreContent.MINIATURE_STATUE_ITEM.get());
        var tag = MiniatureStatueItem.appearanceTag(waxed, finish, pose);
        tag.store("golem", UUIDUtil.CODEC, entry.id());
        tag.store("token", UUIDUtil.CODEC, entry.token());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, name);
        return stack;
    }
}
