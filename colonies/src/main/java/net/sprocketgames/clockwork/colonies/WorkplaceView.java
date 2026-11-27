package net.sprocketgames.clockwork.colonies;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

public record WorkplaceView(int revision, @Nullable Component worker,
                            List<Candidate> candidates, List<Output> outputs, List<Item> focuses,
                            boolean recovery, WorkplaceProgressView progress, List<Optional<Item>> focusInputs) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Item>> FOCUS = ByteBufCodecs.optional(ITEM);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Item>> FOCUSES = ITEM.apply(ByteBufCodecs.list(WorkplaceProgress.MAX_LEVEL));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Optional<Item>>> FOCUS_INPUTS =
            FOCUS.apply(ByteBufCodecs.list(ForgeCatalog.INPUT_SLOTS));
    static final StreamCodec<RegistryFriendlyByteBuf, List<Candidate>> CANDIDATES = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Candidate::id, ComponentSerialization.TRUSTED_STREAM_CODEC, Candidate::name,
            BlockPos.STREAM_CODEC, Candidate::position, Candidate::new
    ).apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Output>> OUTPUTS = StreamCodec.composite(
            ITEM, Output::item, ByteBufCodecs.BOOL, Output::usable, ByteBufCodecs.VAR_INT, Output::count,
            ByteBufCodecs.optional(ITEM), Output::requiredTool, Output::new
    ).apply(ByteBufCodecs.list());

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(revision);
        ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.encode(buf, java.util.Optional.ofNullable(worker));
        CANDIDATES.encode(buf, candidates);
        OUTPUTS.encode(buf, outputs);
        FOCUSES.encode(buf, focuses);
        buf.writeBoolean(recovery);
        WorkplaceProgressView.CODEC.encode(buf, progress);
        FOCUS_INPUTS.encode(buf, focusInputs);
    }

    private static WorkplaceView read(RegistryFriendlyByteBuf buf) {
        return new WorkplaceView(buf.readVarInt(), ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.decode(buf).orElse(null), CANDIDATES.decode(buf),
                OUTPUTS.decode(buf), FOCUSES.decode(buf), buf.readBoolean(), WorkplaceProgressView.CODEC.decode(buf), FOCUS_INPUTS.decode(buf));
    }

    public record Output(Item item, boolean usable, int count, Optional<Item> requiredTool) {
        public Output(Item item, boolean usable, int count) {
            this(item, usable, count, Optional.empty());
        }

        public Output(Item item, boolean usable) {
            this(item, usable, 1);
        }
    }

    public record Candidate(UUID id, Component name, BlockPos position) {}

    public record Update(int menuId, WorkplaceView view) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ClockworkColonies.id("workplace_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> STREAM_CODEC =
                StreamCodec.of((buf, packet) -> {
                    buf.writeVarInt(packet.menuId);
                    packet.view.write(buf);
                }, buf -> new Update(buf.readVarInt(), WorkplaceView.read(buf)));

        @Override
        public Type<Update> type() {
            return TYPE;
        }
    }

    public record SelectFocus(int menuId, int revision, Optional<Item> item) implements CustomPacketPayload {
        public static final Type<SelectFocus> TYPE = new Type<>(ClockworkColonies.id("workplace_focus"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SelectFocus> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SelectFocus::menuId, ByteBufCodecs.VAR_INT, SelectFocus::revision,
                FOCUS, SelectFocus::item, SelectFocus::new);

        @Override
        public Type<SelectFocus> type() {
            return TYPE;
        }
    }

    public record AssignWorker(int menuId, int revision, UUID worker) implements CustomPacketPayload {
        public static final Type<AssignWorker> TYPE = new Type<>(ClockworkColonies.id("assign_worker"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AssignWorker> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AssignWorker::menuId, ByteBufCodecs.VAR_INT, AssignWorker::revision,
                UUIDUtil.STREAM_CODEC, AssignWorker::worker, AssignWorker::new);

        @Override
        public Type<AssignWorker> type() {
            return TYPE;
        }
    }
}
