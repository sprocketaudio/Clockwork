package net.sprocketgames.clockwork.core.menu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AnvilMenu;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;

public record MenuRename(int menuId, String name) implements CustomPacketPayload {
    public static final Type<MenuRename> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "rename"));
    private static final StreamCodec<RegistryFriendlyByteBuf, MenuRename> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MenuRename::menuId,
            ByteBufCodecs.stringUtf8(AnvilMenu.MAX_NAME_LENGTH), MenuRename::name,
            MenuRename::new);

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("4").playToServer(TYPE, CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof Target target
                    && player.containerMenu.containerId == packet.menuId()) {
                target.rename(player, packet.name());
            }
        });
    }

    @Override
    public Type<MenuRename> type() {
        return TYPE;
    }

    public interface Target {
        boolean rename(ServerPlayer player, String name);
    }
}
