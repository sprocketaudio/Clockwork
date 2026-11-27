package net.sprocketgames.clockwork.core.building;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

public interface AdminBuildingLevel {
    int changeBuildingLevel(ServerPlayer player, BlockPos pos, BlockState state, boolean upgrade) throws CommandSyntaxException;

    static CommandSyntaxException failure(String reason) {
        return new SimpleCommandExceptionType(Component.translatable("clockwork_core.command." + reason)).create();
    }
}
