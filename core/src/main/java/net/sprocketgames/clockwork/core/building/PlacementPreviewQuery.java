package net.sprocketgames.clockwork.core.building;

import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;

/** Read-only, server-authoritative validation for a placement ghost. */
public record PlacementPreviewQuery(int sequence, InteractionHand hand, BlockHitResult hit, Identifier item,
                                    BlockPos origin, Direction facing) implements CustomPacketPayload {
    public static final Type<PlacementPreviewQuery> TYPE = new Type<>(id("placement_preview_query"));
    private static final StreamCodec<RegistryFriendlyByteBuf, PlacementPreviewQuery> CODEC = StreamCodec.of(
            (buffer, query) -> {
                buffer.writeVarInt(query.sequence);
                buffer.writeEnum(query.hand);
                buffer.writeBlockHitResult(query.hit);
                buffer.writeIdentifier(query.item);
                buffer.writeBlockPos(query.origin);
                buffer.writeEnum(query.facing);
            }, buffer -> new PlacementPreviewQuery(buffer.readVarInt(), buffer.readEnum(InteractionHand.class),
                    buffer.readBlockHitResult(), buffer.readIdentifier(), buffer.readBlockPos(), buffer.readEnum(Direction.class)));
    private static final WeakHashMap<ServerPlayer, Long> LAST_CHECK = new WeakHashMap<>();

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (query, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                long tick = player.level().getGameTime();
                var last = LAST_CHECK.put(player, tick);
                if (last == null || last.longValue() != tick) {
                    PacketDistributor.sendToPlayer(player, new Result(query.sequence, query.allows(player)));
                }
            }
        }).playToClient(Result.TYPE, Result.CODEC);
    }

    boolean allows(ServerPlayer player) {
        var level = player.level();
        var stack = player.getItemInHand(hand);
        var pos = hit.getBlockPos();
        var offset = hit.getLocation().subtract(Vec3.atCenterOf(pos));
        if (!(stack.getItem() instanceof MiniatureBuildingItem building) || !BuiltInRegistries.ITEM.getKey(building).equals(item)
                || player.isSpectator() || player.getCooldowns().isOnCooldown(stack)
                || !(Math.abs(offset.x) < 1.0000001 && Math.abs(offset.y) < 1.0000001 && Math.abs(offset.z) < 1.0000001)
                || !player.isWithinBlockInteractionRange(pos, 1.0) || !level.hasChunkAt(pos)
                || !level.isInWorldBounds(pos) || !level.mayInteract(player, pos)
                || level.getServer().isUnderSpawnProtection(level, pos, player)) {
            return false;
        }
        var clicked = level.getBlockState(pos);
        if (!clicked.getBlock().isEnabled(level.enabledFeatures())
                || (!player.isSecondaryUseActive() && (clicked.getBlock() instanceof MiniatureOutline || clicked.getMenuProvider(level, pos) != null))
                || (!player.getAbilities().mayBuild && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, pos, false)))) {
            return false;
        }
        var place = new BlockPlaceContext(player, hand, stack, hit);
        var placement = building.placement(place);
        return placement.origin().equals(origin) && placement.state().getValue(BlockStateProperties.HORIZONTAL_FACING) == facing
                && building.checkPlacement(place, placement);
    }

    @Override
    public Type<PlacementPreviewQuery> type() { return TYPE; }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, name);
    }

    public record Result(int sequence, boolean allowed) implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(id("placement_preview_result"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Result::sequence, ByteBufCodecs.BOOL, Result::allowed, Result::new);

        @Override
        public Type<Result> type() { return TYPE; }
    }
}
