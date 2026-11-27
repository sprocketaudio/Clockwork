package net.sprocketgames.clockwork.colonies;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.menu.MenuRename;
import org.jspecify.annotations.Nullable;

public final class FacilityName {
    private final @Nullable ServerPlayer owner;
    private final @Nullable BlockPos tile;
    private final ColoniesData.@Nullable Facility facility;
    private String value = "";

    FacilityName(@Nullable ServerPlayer owner, @Nullable BlockPos tile, ColoniesData.@Nullable Facility facility) {
        this.owner = owner;
        this.tile = tile;
        this.facility = facility;
    }

    public String value() {
        return value;
    }

    public Component title(Component fallback) {
        return value.isEmpty() ? fallback : Component.literal(value);
    }

    boolean rename(AbstractContainerMenu menu, ServerPlayer player, String name) {
        if (owner != player || tile == null || facility == null || name.length() > AnvilMenu.MAX_NAME_LENGTH) {
            return false;
        }
        if (player.isSpectator() || !menu.stillValid(player)
                || !ClaimAccess.canEdit(player.level(), player, InteractionHand.MAIN_HAND, tile)) {
            StatusMessage.show(player, Component.translatable("clockwork_colonies.ui.rename_workplace_restricted"));
            return false;
        }
        facility.setCustomName(StringUtil.filterText(name).strip());
        sync(menu);
        return true;
    }

    void sync(AbstractContainerMenu menu) {
        if (owner != null && facility != null && !value.equals(facility.customName()) && menu.stillValid(owner)) {
            value = facility.customName();
            if (!owner.isFakePlayer()) {
                PacketDistributor.sendToPlayer(owner, new Update(menu.containerId, value));
            }
        }
    }

    public interface Menu extends MenuRename.Target {
        FacilityName facilityName();

        @Override
        default boolean rename(ServerPlayer player, String name) {
            return player.containerMenu == this && facilityName().rename(player.containerMenu, player, name);
        }
    }

    public record Update(int menuId, String name) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ClockworkColonies.id("facility_name"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Update::menuId,
                ByteBufCodecs.stringUtf8(AnvilMenu.MAX_NAME_LENGTH), Update::name,
                Update::new);

        @Override
        public Type<Update> type() {
            return TYPE;
        }

        public void apply(AbstractContainerMenu menu) {
            if (menu.containerId == menuId && menu instanceof Menu named) {
                named.facilityName().value = name;
            }
        }
    }
}
