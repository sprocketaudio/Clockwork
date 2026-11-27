package net.sprocketgames.clockwork.core.golem;

import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.tags.BlockTags;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.level.block.Blocks;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import org.jspecify.annotations.Nullable;

public final class CopperTongs extends Item {
    public CopperTongs(Properties properties) { super(properties.stacksTo(1)); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        if (StatueIdentity.read(stack) == null) {
            tooltip.accept(Component.translatable("clockwork_core.tongs.pick_up").withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("clockwork_core.tongs.put_down").withStyle(ChatFormatting.GRAY));
    }

    static CompoundTag snapshot(ServerLevel level, MiniatureGolem worker) {
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        worker.saveWithoutId(out);
        var tag = out.buildResult();
        tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(worker.getType()).toString());
        return tag;
    }

    static void loadBody(ServerLevel level, MiniatureGolem worker, CompoundTag body) {
        worker.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body));
    }

    static boolean canSetStatue(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty() && !state.hasBlockEntity();
    }

    private static boolean mayMove(GolemRecords.Entry entry, ServerLevel level, Player player) {
        return !player.isSpectator() && (entry.settlement().isEmpty() || entry.mayManage(level, player));
    }

    InteractionResult takeLiving(Player player, InteractionHand hand, MiniatureGolem worker) {
        if (!(worker.level() instanceof ServerLevel level)) return InteractionResult.CONSUME;
        var stack = player.getItemInHand(hand);
        if (StatueIdentity.read(stack) != null || !worker.isAlive() || worker.isPassenger() || worker.isVehicle()
                || player.isSpectator() || !ClaimAccess.canEdit(level, player, hand, worker.blockPosition())) return InteractionResult.FAIL;
        var records = GolemRecords.get(level);
        var entry = worker.record(level);
        if (entry == null) entry = records.pendingFreeze(worker.getUUID(), worker.identityToken());
        if (entry == null && worker.identityToken() == null) {
            worker.setIdentityToken(java.util.UUID.randomUUID());
            entry = records.trackIndependent(worker.getUUID(), worker.identityToken());
        }
        if (entry == null || !mayMove(entry, level, player)) return InteractionResult.FAIL;
        worker.suspendWork(level);
        var body = snapshot(level, worker);
        var form = entry.form() == GolemRecords.Form.FREEZING ? GolemRecords.Form.CARRIED_FROZEN : GolemRecords.Form.CARRIED_LIVING;
        fill(stack, records.carry(entry, form), worker.getCustomName(), worker.isWaxCoated(), body,
                CopperGolemStatueBlock.Pose.STANDING, worker.getDirection());
        worker.discard();
        return InteractionResult.SUCCESS_SERVER;
    }

    InteractionResult takeStatue(Level world, BlockPos pos, BlockState state, Player player, InteractionHand hand) {
        if (!(world instanceof ServerLevel level)) return InteractionResult.CONSUME;
        var stack = player.getItemInHand(hand);
        if (StatueIdentity.read(stack) != null || !ClaimAccess.canEdit(level, player, hand, pos)
                || !(level.getBlockEntity(pos) instanceof MiniatureStatueData statue)) return InteractionResult.FAIL;
        var entry = statue.resolve(level);
        if (entry == null || !mayMove(entry, level, player)) return InteractionResult.FAIL;
        boolean discovery = statue.isDiscoveryStatue();
        var body = statue.snapshot();
        if (!level.removeBlock(pos, false)) return InteractionResult.FAIL;
        fill(stack, GolemRecords.get(level).carry(entry, GolemRecords.Form.CARRIED_STATUE), statue.name(), statue.waxed(),
                body, state.getValue(CopperGolemStatueBlock.POSE), state.getValue(CopperGolemStatueBlock.FACING));
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.store("finish", net.minecraft.world.level.block.WeatheringCopper.WeatherState.CODEC, statue.finish()));
        if (discovery && player instanceof net.minecraft.server.level.ServerPlayer collector) GolemMilestones.discoveryRecovered(collector);
        return InteractionResult.SUCCESS_SERVER;
    }

    private static void fill(ItemStack stack, GolemRecords.Entry entry, @Nullable Component name, boolean waxed,
                             CompoundTag body, CopperGolemStatueBlock.Pose pose, Direction facing) {
        var tag = new CompoundTag();
        tag.store("golem", UUIDUtil.CODEC, entry.id());
        tag.store("token", UUIDUtil.CODEC, entry.token());
        tag.putBoolean("waxed", waxed);
        tag.store("pose", CopperGolemStatueBlock.Pose.CODEC, pose);
        tag.store("facing", Direction.CODEC, facing);
        tag.put("body", body);
        if (name != null) tag.store("name", ComponentSerialization.CODEC, name);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("clockwork_core.tongs.carrying",
                name == null ? CoreContent.MINIATURE_GOLEM.get().getDescription() : name))));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var stack = context.getItemInHand();
        var identity = StatueIdentity.read(stack);
        if (identity == null) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.CONSUME;
        var player = context.getPlayer();
        var pos = context.getClickedPos().above();
        if (player == null || context.getClickedFace() != Direction.UP || !level.isInWorldBounds(pos)
                || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !ClaimAccess.canEdit(level, player, context.getHand(), pos) || !SupportedBuilding.supported(level, pos)
                || level.getBlockState(pos).is(BlockTags.FIRE)
                || level.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK)
                || !canSetStatue(level, pos)) return InteractionResult.FAIL;
        var records = GolemRecords.get(level);
        var entry = records.carried(identity.id(), identity.token());
        if (entry == null || !mayMove(entry, level, player)) return InteractionResult.FAIL;
        var tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
        var body = tag.getCompoundOrEmpty("body");
        if (entry.form() == GolemRecords.Form.CARRIED_LIVING) {
            var type = EntityType.byString(body.getStringOr("id", "")).orElse(null);
            if (type == null || !(type.create(level, EntitySpawnReason.TRIGGERED) instanceof MiniatureGolem worker)) return InteractionResult.FAIL;
            loadBody(level, worker, body);
            worker.setUUID(entry.id());
            worker.setIdentityToken(entry.token());
            worker.setMembership(entry.membership());
            worker.snapTo(Vec3.atBottomCenterOf(pos));
            worker.setDeltaMovement(Vec3.ZERO);
            if (!level.noCollision(worker, worker.getBoundingBox()) || !level.getEntities(worker, worker.getBoundingBox()).isEmpty()
                    || !level.addFreshEntity(worker)) return InteractionResult.FAIL;
            records.restoreLiving(entry);
            records.observe(entry, GolemRoster.Sighting.of(level, pos, worker.getCustomName()));
        } else {
            var facing = tag.read("facing", Direction.CODEC).orElse(Direction.NORTH);
            var state = CoreContent.MINIATURE_STATUE.get().defaultBlockState()
                    .setValue(CopperGolemStatueBlock.FACING, facing).setValue(CopperGolemStatueBlock.POSE, MiniatureStatueItem.pose(stack));
            if (!level.isUnobstructed(state, pos, CollisionContext.empty())
                    || !level.setBlockAndUpdate(pos, state)) return InteractionResult.FAIL;
            var statue = (MiniatureStatueData) level.getBlockEntity(pos);
            statue.setSnapshot(body);
            statue.set(records.place(entry), tag.read("name", ComponentSerialization.CODEC).orElse(null), identity.waxed(),
                    MiniatureStatueItem.finish(stack));
        }
        stack.remove(DataComponents.CUSTOM_DATA);
        stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        stack.remove(DataComponents.LORE);
        return InteractionResult.SUCCESS_SERVER;
    }
}
