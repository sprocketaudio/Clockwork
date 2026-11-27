package net.sprocketgames.clockwork.core.golem;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.component.CustomData;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class MiniatureStatueBlock extends Block implements EntityBlock {
    private static final double HALF_WIDTH = 5 * MiniatureGolem.SCALE;
    private static final VoxelShape SHAPE = Block.box(8 - HALF_WIDTH, 0, 8 - HALF_WIDTH,
            8 + HALF_WIDTH, 14 * MiniatureGolem.SCALE, 8 + HALF_WIDTH);

    public MiniatureStatueBlock(Properties properties) {
        super(properties.dynamicShape());
        registerDefaultState(defaultBlockState().setValue(CopperGolemStatueBlock.FACING, Direction.NORTH)
                .setValue(CopperGolemStatueBlock.POSE, CopperGolemStatueBlock.Pose.STANDING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CopperGolemStatueBlock.FACING, CopperGolemStatueBlock.POSE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() != null
                && !ClaimAccess.canEdit(level, context.getPlayer(), context.getHand(), context.getClickedPos())) {
            return null;
        }
        return defaultBlockState().setValue(CopperGolemStatueBlock.FACING, context.getHorizontalDirection().getOpposite())
                .setValue(CopperGolemStatueBlock.POSE, MiniatureStatueItem.pose(context.getItemInHand()));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        var stack = new ItemStack(CoreContent.MINIATURE_STATUE_ITEM.get());
        if (level.getBlockEntity(pos) instanceof MiniatureStatueData data) {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(MiniatureStatueItem.appearanceTag(
                    data.waxed(), data.finish(), state.getValue(CopperGolemStatueBlock.POSE))));
        }
        return stack;
    }

    public static TownHallData.@Nullable Settlement revivalSite(ServerLevel level, Player player, BlockPos pos) {
        var settlement = TownHallData.get(level).forOwner(SettlementOwner.of(player));
        return settlement != null && settlement.location().dimension().equals(level.dimension().identifier())
                && settlement.contains(pos) ? settlement : null;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiniatureStatueData(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (level.getBlockEntity(pos) instanceof MiniatureStatueData data) {
            var offset = data.offset();
            if (!offset.equals(Vec3.ZERO)) return SHAPE.move(offset.x, offset.y, offset.z);
        }
        return SHAPE;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof MiniatureStatueData data) {
            data.finishCreativePlacement(server);
            if (data.identity == null) return;
            var records = GolemRecords.get(server);
            var portable = records.find(data.identity.id(), data.identity.token(), GolemRecords.Form.PORTABLE);
            if (portable != null) {
                records.place(portable);
            }
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof CopperTongs tongs) return tongs.takeStatue(level, pos, state, player, hand);
        if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && player.getOffhandItem().getItem() instanceof CopperTongs) return InteractionResult.PASS;
        boolean waxing = stack.is(Items.HONEYCOMB);
        boolean scraping = stack.is(ItemTags.AXES);
        if (!waxing && !scraping && hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (!waxing && !scraping && stack.isEmpty()
                && (player.getOffhandItem().is(ItemTags.AXES) || player.getOffhandItem().is(Items.HONEYCOMB))) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.CONSUME;
        }
        if (!(server.getBlockEntity(pos) instanceof MiniatureStatueData data) || data.identity == null) {
            return InteractionResult.FAIL;
        }
        var records = GolemRecords.get(server);
        var entry = data.resolve(server);
        if (entry == null) {
            return InteractionResult.FAIL;
        }
        if (!waxing && !scraping && !player.isShiftKeyDown() && player instanceof ServerPlayer viewer) {
            data.openProfile(viewer, entry);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (player.isSpectator() || !ClaimAccess.canEdit(server, player, hand, pos)
                || entry.settlement().isPresent() && !entry.mayManage(server, player)) return InteractionResult.FAIL;
        if (!waxing && !scraping) {
            server.setBlockAndUpdate(pos, state.cycle(CopperGolemStatueBlock.POSE));
            server.playSound(null, pos, SoundEvents.COPPER_GOLEM_BECOME_STATUE, SoundSource.BLOCKS);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (waxing) {
            if (data.identity.waxed()) {
                return InteractionResult.CONSUME;
            }
            data.setWaxed(true);
            stack.consume(1, player);
            server.levelEvent(player, 3003, pos, 0);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (data.identity.waxed()) {
            data.setWaxed(false);
            stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            server.levelEvent(player, 3004, pos, 0);
            server.playSound(null, pos, SoundEvents.AXE_SCRAPE, SoundSource.BLOCKS, 1.0F, 1.0F);
            return InteractionResult.SUCCESS_SERVER;
        }
        var settlement = revivalSite(server, player, pos);
        if (settlement == null || entry.settlement().filter(id -> !id.equals(settlement.id())).isPresent()) {
            if (player instanceof ServerPlayer actor) {
                StatusMessage.show(actor, Component.translatable("clockwork_core.golem.statue_outside"));
            }
            return InteractionResult.SUCCESS_SERVER;
        }
        var golem = CoreContent.MINIATURE_GOLEM.get().create(server, EntitySpawnReason.TRIGGERED);
        if (golem == null) {
            return InteractionResult.FAIL;
        }
        var body = data.snapshot();
        if (!body.isEmpty()) CopperTongs.loadBody(server, golem, body);
        golem.setUUID(entry.id());
        golem.setIdentityToken(entry.token());
        golem.setCustomName(data.name);
        golem.setWeatherState(body.isEmpty() && data.finish() == WeatherState.OXIDIZED ? WeatherState.WEATHERED : data.finish());
        golem.nextWeatheringTick = -1L;
        var feet = Vec3.atBottomCenterOf(pos).add(data.offset());
        golem.snapTo(feet.x, feet.y, feet.z, state.getValue(CopperGolemStatueBlock.FACING).toYRot(), 0);
        if (!server.addFreshEntity(golem)) {
            return InteractionResult.FAIL;
        }
        var revived = records.revive(entry, settlement.id(), settlement.workerCapacity());
        golem.setMembership(revived.membership());
        records.observe(revived, GolemRoster.Sighting.of(server, pos, golem.getCustomName()));
        server.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
        playRevivalEffects(server, pos);
        GolemMilestones.revived(server, golem, revived, player instanceof ServerPlayer actor ? actor : null);
        return InteractionResult.SUCCESS_SERVER;
    }

    static void playRevivalEffects(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.AXE_SCRAPE, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.levelEvent(null, LevelEvent.PARTICLES_SCRAPE, pos, 0);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack tool,
                                       boolean willHarvest, FluidState fluid) {
        if (level instanceof ServerLevel server && !ClaimAccess.canEdit(server, player, InteractionHand.MAIN_HAND, pos)) {
            return false;
        }
        var marker = level.getBlockEntity(pos);
        if (level instanceof ServerLevel server && marker instanceof MiniatureStatueData statue) {
            var entry = statue.resolve(server);
            if (entry != null && entry.settlement().isPresent() && !entry.mayManage(server, player)) return false;
        }
        if (!super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid)) {
            return false;
        }
        if (level instanceof ServerLevel server && marker instanceof MiniatureStatueData data && data.identity != null) {
            var records = GolemRecords.get(server);
            var entry = data.resolve(server);
            if (entry != null) {
                GolemRoster.recordDeparture(server, entry, GolemRoster.Sighting.of(server, pos, data.name), false);
                var portable = records.pickUp(entry);
                WorkerActivity.Extension.unregister(server, entry.id());
                var packed = StatueIdentity.item(portable, data.name, data.identity.waxed(), data.finish(),
                        state.getValue(CopperGolemStatueBlock.POSE));
                var body = data.snapshot();
                if (!body.isEmpty()) CustomData.update(
                        DataComponents.CUSTOM_DATA, packed, tag -> tag.put("body", body));
                popResource(server, pos, packed);
                if (data.isDiscoveryStatue() && player instanceof ServerPlayer collector
                        && server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS)) {
                    GolemMilestones.discoveryRecovered(collector);
                }
                entry.settlement().ifPresent(settlement -> GolemMilestones.rosterChanged(server, settlement));
            }
        }
        return true;
    }
}
