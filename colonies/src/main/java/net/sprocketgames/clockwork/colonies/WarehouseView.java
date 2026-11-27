package net.sprocketgames.clockwork.colonies;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record WarehouseView(int revision, WorkplaceProgressView progress, List<Optional<Component>> haulers,
                            List<WorkplaceView.Candidate> candidates, boolean recovery, Map<Integer, Identifier> reservations) {
    private static final StreamCodec<RegistryFriendlyByteBuf, WarehouseView> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WarehouseView::revision,
            WorkplaceProgressView.CODEC, WarehouseView::progress,
            ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(3)), WarehouseView::haulers,
            WorkplaceView.CANDIDATES, WarehouseView::candidates,
            ByteBufCodecs.BOOL, WarehouseView::recovery,
            ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, Identifier, Map<Integer, Identifier>>map(
                    HashMap::new, ByteBufCodecs.VAR_INT, Identifier.STREAM_CODEC, WarehouseStock.SLOTS), WarehouseView::reservations,
            WarehouseView::new);

    public record Update(int menuId, WarehouseView view) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ClockworkColonies.id("warehouse_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Update::menuId, WarehouseView.CODEC, Update::view, Update::new);

        @Override
        public Type<Update> type() { return TYPE; }
    }

    public record Change(int menuId, int revision, int position, Optional<UUID> worker) implements CustomPacketPayload {
        static final Type<Change> TYPE = new Type<>(ClockworkColonies.id("warehouse_hauler"));
        static final StreamCodec<RegistryFriendlyByteBuf, Change> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Change::menuId, ByteBufCodecs.VAR_INT, Change::revision,
                ByteBufCodecs.VAR_INT, Change::position, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional),
                Change::worker, Change::new);

        @Override
        public Type<Change> type() { return TYPE; }
    }
}
