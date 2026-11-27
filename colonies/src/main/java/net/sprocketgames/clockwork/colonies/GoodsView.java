package net.sprocketgames.clockwork.colonies;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

public record GoodsView(long revision, List<ItemStack> stacks, boolean blocked) {
    public static final int CAPACITY = GoodsBuffer.CAPACITY;
    static final GoodsView EMPTY = new GoodsView(-1, List.of(), false);
    private static final StreamCodec<RegistryFriendlyByteBuf, GoodsView> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, GoodsView::revision, ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(CAPACITY)), GoodsView::stacks,
            ByteBufCodecs.BOOL, GoodsView::blocked, GoodsView::new);

    public int count() {
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    public record Take(int menuId, long revision, int stack) implements CustomPacketPayload {
        public static final Type<Take> TYPE = new Type<>(ClockworkColonies.id("take_workplace_goods"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Take> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Take::menuId, ByteBufCodecs.VAR_LONG, Take::revision,
                ByteBufCodecs.VAR_INT, Take::stack, Take::new);

        @Override
        public Type<Take> type() { return TYPE; }
    }

    public record Update(int menuId, GoodsView goods) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ClockworkColonies.id("workplace_goods"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Update::menuId, GoodsView.CODEC, Update::goods, Update::new);

        @Override
        public Type<Update> type() { return TYPE; }
    }
}
