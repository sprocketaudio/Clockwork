
package net.sprocketgames.clockwork.core.townhall;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;

public final class TownHallOptions {
    private static Extension extension;

    private TownHallOptions() {}

    public static void registerExtension(Extension provider) {
        extension = provider;
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("3").playToClient(Update.TYPE, Update.CODEC)
                .playToClient(GolemRoster.Highlight.TYPE, GolemRoster.Highlight.CODEC)
                .playToServer(GolemRoster.Locate.TYPE, GolemRoster.Locate.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof DetailsMenu menu
                            && menu.containerId == packet.menuId()) {
                        menu.locateWorker(player, packet.row());
                    }
                });
    }

    public static Optional<View> view(ServerPlayer player, BlockPos origin) {
        return extension == null ? Optional.empty() : extension.view(player, origin);
    }

    public static boolean invoke(ServerPlayer player, BlockPos origin, int choice) {
        return extension != null && choice >= 0 && choice <= 2 && extension.invoke(player, origin, choice);
    }

    public interface Extension {
        Optional<View> view(ServerPlayer player, BlockPos origin);
        boolean invoke(ServerPlayer player, BlockPos origin, int choice);
    }

    public record Choice(Component label, Component preview, Component price, Component help, boolean allowed) {
        static final StreamCodec<RegistryFriendlyByteBuf, Choice> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Choice::label,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Choice::preview,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Choice::price,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Choice::help,
                ByteBufCodecs.BOOL, Choice::allowed,
                Choice::new);
    }

    public record Workforce(int working, int idle, int unavailable) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Workforce> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Workforce::working,
                ByteBufCodecs.VAR_INT, Workforce::idle,
                ByteBufCodecs.VAR_INT, Workforce::unavailable,
                Workforce::new);
    }

    public record View(Component balance, int territory, int admitted, int capacity, Workforce workforce, List<Choice> choices) {
        private static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, View::balance,
                ByteBufCodecs.VAR_INT, View::territory,
                ByteBufCodecs.VAR_INT, View::admitted,
                ByteBufCodecs.VAR_INT, View::capacity,
                Workforce.CODEC, View::workforce,
                Choice.CODEC.apply(ByteBufCodecs.list(3)), View::choices,
                View::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, Optional<View>> OPTIONAL_CODEC =
                ByteBufCodecs.optional(CODEC);
    }

    public record Update(int menuId, Optional<View> options) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(Identifier.fromNamespaceAndPath("clockwork_core", "town_hall_options"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Update::menuId, View.OPTIONAL_CODEC, Update::options, Update::new);

        @Override
        public Type<Update> type() { return TYPE; }
    }
}
