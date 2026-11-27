
package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

public final class TradeMenu extends AbstractContainerMenu {
    public static final int EXPORT_SLOTS = ColonyTrade.SLOTS;
    private final @Nullable ServerPlayer owner;
    private final @Nullable BlockPos hall;
    private final @Nullable UUID colony;
    private final Inventory inventory;
    private View view;
    private long refreshAt;

    private TradeMenu(int id, Inventory inventory, @Nullable ServerPlayer owner, @Nullable BlockPos hall,
                      @Nullable UUID colony, View view) {
        super(ColoniesContent.TRADE_MENU.get(), id);
        this.owner = owner;
        this.hall = hall;
        this.colony = colony;
        this.view = view;
        this.inventory = inventory;
        addStandardInventorySlots(inventory, 35, 133);
    }

    static TradeMenu read(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        return new TradeMenu(id, inventory, null, null, null, View.CODEC.decode(buffer));
    }

    static void open(ServerPlayer player, BlockPos origin, UUID colony) {
        var view = buildView(player, colony);
        player.openMenu(new SimpleMenuProvider((id, inv, viewer) -> new TradeMenu(id, inv, player, origin, colony, view),
                ColonyTradeOptions.text("title")), buffer -> View.CODEC.encode(buffer, view));
    }

    public View view() { return view; }

    @Override
    public boolean stillValid(Player player) {
        if (owner == null) return true;
        if (player != owner || hall == null) return false;
        var live = ColonyTradeOptions.hall(owner, hall);
        return live != null && live.id().equals(colony);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (!(index < 27 ? moveItemStackTo(stack, 27, 36, false) : moveItemStackTo(stack, 0, 27, false))) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button >= 0 && button < EXPORT_SLOTS && !getCarried().isEmpty()) {
            return select(player, button, BuiltInRegistries.ITEM.getKey(getCarried().getItem()));
        }
        return button >= EXPORT_SLOTS && button < 2 * EXPORT_SLOTS && select(player, button - EXPORT_SLOTS, null);
    }

    boolean select(Player player, int slot, @Nullable Identifier item) {
        if (player.containerMenu != this || owner == null || colony == null || !stillValid(player)
                || slot < 0 || slot >= EXPORT_SLOTS) return false;
        var level = owner.level();
        var data = ColoniesData.get(level);
        var state = data.trade(colony);
        if (item != null) {
            var product = BuiltInRegistries.ITEM.getValue(item);
            var catalog = TradeCatalog.at(level);
            if (!catalog.products(level).contains(product) || catalog.value(level, product) == 0
                    || state.exports().entrySet().stream().anyMatch(current -> current.getKey() != slot && current.getValue().equals(item))) {
                return false;
            }
        }
        data.setTrade(colony, state.select(slot, item));
        sync();
        return true;
    }

    public void positionInventory(int x, int y) {
        for (int index = 0; index < 36; index++) {
            int rowY = index < 27 ? y + index / 9 * 18 : y + 58;
            var slot = new Slot(inventory, index < 27 ? index + 9 : index - 27, x + index % 9 * 18, rowY);
            slot.index = index;
            slots.set(index, slot);
        }
    }

    @Override
    public void broadcastChanges() {
        if (owner != null && stillValid(owner) && owner.level().getGameTime() >= refreshAt) {
            refreshAt = owner.level().getGameTime() + 20;
            sync();
        }
        super.broadcastChanges();
    }

    private void sync() {
        if (owner == null || colony == null) return;
        var next = buildView(owner, colony);
        if (!view.equals(next)) {
            view = next;
            if (!owner.isFakePlayer()) PacketDistributor.sendToPlayer(owner, new Update(containerId, view));
        }
    }

    private static View buildView(ServerPlayer player, UUID colony) {
        var level = player.level();
        var data = ColoniesData.get(level);
        var state = data.trade(colony);
        var catalog = TradeCatalog.at(level);
        var available = new HashSet<net.minecraft.world.item.Item>();
        for (var producer : data.producers(colony)) {
            if (!ProducerWork.available(level, producer) || producer.worker() == null) continue;
            if (producer.kind() == FacilityKind.FORGE) {
                ForgeWork.operations(level, producer).forEach(operation -> available.add(operation.output().getItem()));
            } else {
                for (var output : producer.outputs(level)) {
                    if (output.usable() && (producer.focuses().isEmpty() || producer.focuses().contains(output.item()))) {
                        available.add(output.item());
                    }
                }
            }
        }

        var products = new ArrayList<Product>();
        catalog.products(level).stream().sorted(Comparator.comparing(BuiltInRegistries.ITEM::getKey)).forEach(item -> {
            int credits = catalog.value(level, item);
            if (credits > 0) products.add(new Product(BuiltInRegistries.ITEM.getKey(item), credits, available.contains(item)));
        });
        var exports = new ArrayList<Optional<Identifier>>(EXPORT_SLOTS);
        for (int slot = 0; slot < EXPORT_SLOTS; slot++) exports.add(Optional.ofNullable(state.exports().get(slot)));
        var haulers = data.warehouses(colony).stream().anyMatch(warehouse ->
                ProducerWork.available(level, warehouse) && java.util.stream.IntStream.range(0, warehouse.level())
                        .anyMatch(slot -> warehouse.hauler(slot) != null));
        int status = products.stream().noneMatch(product -> state.exports().containsValue(product.item())) ? 0 : haulers ? 2 : 1;
        return new View(state.credits(), exports, products, status);
    }

    public record Product(Identifier item, int credits, boolean available) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Product> CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Product::item, ByteBufCodecs.VAR_INT, Product::credits,
                ByteBufCodecs.BOOL, Product::available, Product::new);
    }

    public record View(long credits, List<Optional<Identifier>> exports, List<Product> products, int status) {
        private static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, View::credits,
                ByteBufCodecs.optional(Identifier.STREAM_CODEC).apply(ByteBufCodecs.list(EXPORT_SLOTS)), View::exports,
                Product.CODEC.apply(ByteBufCodecs.list()), View::products,
                ByteBufCodecs.VAR_INT, View::status, View::new);

        public View {
            exports = List.copyOf(exports);
            products = List.copyOf(products);
        }
    }

    public record Update(int menuId, View view) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ClockworkColonies.id("trade_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Update::menuId, View.CODEC, Update::view, Update::new);

        @Override
        public Type<Update> type() { return TYPE; }

        public void apply(AbstractContainerMenu menu) {
            if (menu.containerId == menuId && menu instanceof TradeMenu trade) trade.view = view;
        }
    }

    public record Select(int menuId, int slot, Identifier item) implements CustomPacketPayload {
        public static final Type<Select> TYPE = new Type<>(ClockworkColonies.id("trade_select"));
        static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Select::menuId, ByteBufCodecs.VAR_INT, Select::slot,
                Identifier.STREAM_CODEC, Select::item, Select::new);

        @Override
        public Type<Select> type() { return TYPE; }
    }
}
