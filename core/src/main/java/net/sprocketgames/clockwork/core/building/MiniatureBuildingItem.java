package net.sprocketgames.clockwork.core.building;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

public abstract class MiniatureBuildingItem extends BlockItem {
    private final SupportedBuilding building;
    private final CenteredMiniature layout;
    private final Direction sourceFacing;
    private final BooleanProperty compact;
    private final IntegerProperty tileX;
    private final IntegerProperty tileZ;
    private final int height;

    protected MiniatureBuildingItem(SupportedBuilding block, Properties properties, CenteredMiniature layout, Direction sourceFacing,
                                    BooleanProperty compact, IntegerProperty tileX, IntegerProperty tileZ, int height) {
        super(block, properties);
        building = block;
        this.layout = layout;
        this.sourceFacing = sourceFacing;
        this.compact = compact;
        this.tileX = tileX;
        this.tileZ = tileZ;
        this.height = height;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable(getDescriptionId() + ".summary").withStyle(ChatFormatting.GRAY));
    }

    public final Placement placement(BlockPlaceContext context) {
        var facing = context.getHorizontalDirection().getOpposite();
        var state = placementState(facing, context);
        var layout = layout(state);
        var rotation = CenteredMiniature.rotation(sourceFacing, facing);
        int width = layout.footprintWidth(rotation);
        int depth = layout.footprintDepth(rotation);
        var target = context.getClickedPos();
        var clicked = context.replacingClickedOnBlock() ? target : target.relative(context.getClickedFace().getOpposite());
        var aim = context.getClickLocation();
        // Vanilla sends the hit as float offsets from the clicked block.
        double hitX = clicked.getX() + (double) (float) (aim.x - clicked.getX());
        double hitZ = clicked.getZ() + (double) (float) (aim.z - clicked.getZ());
        var origin = centeredOrigin(target, hitX, hitZ, width, depth);
        return new Placement(origin, width, depth, state);
    }

    public static BlockPos centeredOrigin(BlockPos target, double hitX, double hitZ, int width, int depth) {
        return new BlockPos(centeredAxis(target.getX(), hitX, width), target.getY(), centeredAxis(target.getZ(), hitZ, depth));
    }

    private static int centeredAxis(int target, double hit, int span) {
        // Even plots snap to the nearer boundary of the targeted block. Odd plots snap to its centre.
        int snap = (span & 1) == 0 && hit >= target + 0.5 ? 1 : 0;
        return target - span / 2 + snap;
    }

    public final boolean checkPlacement(BlockPlaceContext context, Placement placement) {
        var level = context.getLevel();
        var player = context.getPlayer();
        if (player == null || player.isSpectator() || !context.canPlace() || !getBlock().isEnabled(level.enabledFeatures())) {
            return false;
        }
        var collision = CollisionContext.placementContext(player);
        for (var pos : placement.tiles()) {
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !building.hasFoundation(level, pos)
                    || !level.isUnobstructed(tile(placement.state(), placement.origin(), pos), pos, collision)) {
                return false;
            }
            for (int y = 0; y < height; y++) {
                var cell = pos.above(y);
                if (!level.isInWorldBounds(cell) || !level.isEmptyBlock(cell)) {
                    return false;
                }
            }
        }
        if (level instanceof ServerLevel server) {
            var territory = placementTerritory(server, context, placement);
            if (territory == null) {
                return false;
            }
            for (var pos : placement.tiles()) {
                if (!territory.test(pos) || !ClaimAccess.canEdit(server, player, context.getHand(), pos)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public final InteractionResult place(BlockPlaceContext context) {
        if (context.getLevel().isClientSide()) {
            // The server places every tile together after checking ownership and claims.
            return checkPlacement(context, placement(context)) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        return super.place(context);
    }

    @Override
    public final @Nullable BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        var placement = placement(context);
        return checkPlacement(context, placement) ? BlockPlaceContext.at(context, placement.origin(), context.getClickedFace()) : null;
    }

    @Override
    protected final BlockState getPlacementState(BlockPlaceContext context) {
        return placementState(context.getHorizontalDirection().getOpposite(), context);
    }

    @Override
    protected final boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var level = context.getLevel();
        var origin = context.getClickedPos();
        var rotation = CenteredMiniature.rotation(sourceFacing, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        var layout = layout(state);
        var placement = new Placement(origin, layout.footprintWidth(rotation), layout.footprintDepth(rotation), state);
        for (var pos : placement.tiles()) {
            level.setBlock(pos, tile(state, origin, pos), Block.UPDATE_ALL_IMMEDIATE);
        }
        if (level instanceof ServerLevel server) {
            placed(server, context, origin);
            if (context.getPlayer() instanceof ServerPlayer player) {
                // BlockItem plays this sound for other players. The placer has no local block prediction.
                var soundType = state.getSoundType(server, origin, player);
                var sound = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(getPlaceSound(state, server, origin, player));
                player.connection.send(new ClientboundSoundPacket(sound, SoundSource.BLOCKS, origin.getX(), origin.getY(), origin.getZ(),
                        (soundType.getVolume() + 1.0F) / 2.0F, soundType.getPitch() * 0.8F, server.getRandom().nextLong()));
            }
        }
        return true;
    }

    protected CenteredMiniature layout(BlockState state) { return layout; }

    private BlockState placementState(Direction facing, BlockPlaceContext context) {
        var state = getBlock().defaultBlockState().setValue(compact, true).setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        return placementAppearance(context, state);
    }

    protected BlockState placementAppearance(BlockPlaceContext context, BlockState state) {
        return state;
    }

    private BlockState tile(BlockState state, BlockPos origin, BlockPos pos) {
        return state.setValue(tileX, pos.getX() - origin.getX()).setValue(tileZ, pos.getZ() - origin.getZ());
    }

    protected abstract @Nullable Predicate<BlockPos> placementTerritory(ServerLevel level, BlockPlaceContext context, Placement placement);

    protected abstract void placed(ServerLevel level, BlockPlaceContext context, BlockPos origin);

    public record Placement(BlockPos origin, int width, int depth, BlockState state) {
        private Iterable<BlockPos> tiles() {
            return BlockPos.betweenClosed(origin, origin.offset(width - 1, 0, depth - 1));
        }
    }
}
