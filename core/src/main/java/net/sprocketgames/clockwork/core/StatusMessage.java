package net.sprocketgames.clockwork.core;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class StatusMessage {
    private static final int COPPER = 0xffad78;

    private StatusMessage() {}

    public static void show(ServerPlayer player, Component message) {
        player.sendOverlayMessage(message.copy().withColor(COPPER).withStyle(ChatFormatting.BOLD));
    }

    public static void error(ServerPlayer player, Component message) {
        player.sendOverlayMessage(message.copy().withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
    }
}
