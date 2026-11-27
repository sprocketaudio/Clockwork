package net.sprocketgames.clockwork.core.golem;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock.Pose;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.DataMapHooks;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.advancement.ColonyEventTrigger;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import org.jspecify.annotations.Nullable;

public final class ShrinkingMachineData extends BlockEntity {
    public static final int CYCLE_TICKS = 60;

    private ItemStack input = ItemStack.EMPTY;
    private int elapsed;
    private boolean paid;
    private @Nullable UUID ownerId;
    private @Nullable ServerPlayer activeUser;
    private long lastTick = Long.MIN_VALUE;
    private long visualStart;

    public ShrinkingMachineData(BlockPos pos, BlockState state) {
        super(CoreContent.SHRINKING_MACHINE_DATA.get(), pos, state);
    }

    static boolean accepts(ItemStack stack) {
        return statue(stack) != null || (stack.is(CoreContent.CAGE.get()) && AnimalData.read(stack) != null);
    }

    private static @Nullable CopperGolemStatueBlock statue(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CopperGolemStatueBlock statue
                ? statue : null;
    }

    public static WeatherState statueFinish(ItemStack stack) {
        var statue = statue(stack);
        return statue == null ? WeatherState.OXIDIZED : statue.getWeatheringState();
    }

    public static Pose statuePose(ItemStack stack) {
        var pose = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
                .get(CopperGolemStatueBlock.POSE);
        return pose == null ? Pose.STANDING : pose;
    }

    boolean start(ServerLevel server, ServerPlayer player, ItemStack stack) {
        if (!input.isEmpty() || getBlockState().getValue(ShrinkingMachineBlock.ACTIVE)) {
            return false;
        }
        input = stack.copyWithCount(1);
        paid = stack.is(CoreContent.CAGE.get()) || !player.hasInfiniteMaterials();
        if (paid) {
            stack.shrink(1);
        }
        ownerId = player.getUUID();
        activeUser = player;
        lastTick = server.getGameTime();
        setChanged();
        server.setBlock(worldPosition, getBlockState().setValue(ShrinkingMachineBlock.ACTIVE, true), Block.UPDATE_ALL);
        server.playSound(null, worldPosition, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.8F, 1.1F);
        return true;
    }

    void advance(ServerLevel server) {
        if (input.isEmpty()) {
            finish(server);
            return;
        }
        long now = server.getGameTime();
        if (lastTick == now) {
            return;
        }
        boolean resumed = lastTick != now - 1;
        lastTick = now;
        if (++elapsed < CYCLE_TICKS) {
            setChanged();
            if (resumed) {
                var state = getBlockState();
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
            return;
        }

        ItemStack accepted = input;
        var player = ownerId == null ? null : server.getServer().getPlayerList().getPlayer(ownerId);
        if (player == null && activeUser != null && !activeUser.isRemoved()) {
            player = activeUser;
        }
        finish(server);

        var animal = accepted.is(CoreContent.CAGE.get()) ? AnimalData.read(accepted) : null;
        if (animal != null) {
            eject(server, animal.store(new ItemStack(CoreContent.MINIATURE_ANIMAL_ITEM.get())));
        } else {
            var statue = statue(accepted);
            if (statue == null) return;
            var entry = GolemRecords.get(server).createPortable();
            boolean waxed = DataMapHooks.getBlockUnwaxed(statue) != null;
            eject(server, StatueIdentity.item(entry, null, waxed, statue.getWeatheringState(), statuePose(accepted)));
            if (player != null) {
                ColonyEventTrigger.fire(player, ColonyEventTrigger.SHRUNK_GOLEM);
            }
        }
    }

    private void eject(ServerLevel server, ItemStack stack) {
        var front = getBlockState().getValue(ShrinkingMachineBlock.FACING);
        var right = front.getClockWise();
        // Spawn just clear of the machine, in line with the tray.
        double x = worldPosition.getX() + 0.5 + front.getStepX() * 0.63 - right.getStepX() * (0.5 / 16);
        double z = worldPosition.getZ() + 0.5 + front.getStepZ() * 0.63 - right.getStepZ() * (0.5 / 16);
        var drop = new ItemEntity(server, x, worldPosition.getY() + 3.65 / 16, z,
                stack, front.getStepX() * 0.10, 0.08, front.getStepZ() * 0.10);
        drop.setDefaultPickUpDelay();
        server.addFreshEntity(drop);
    }

    private void finish(ServerLevel server) {
        clear();
        setChanged();
        server.setBlock(worldPosition, getBlockState().setValue(ShrinkingMachineBlock.ACTIVE, false), Block.UPDATE_ALL);
    }

    private void clear() {
        input = ItemStack.EMPTY;
        activeUser = null;
        ownerId = null;
        elapsed = 0;
        paid = false;
        lastTick = Long.MIN_VALUE;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        var refund = paid ? input : ItemStack.EMPTY;
        clear();
        if (level instanceof ServerLevel server && !refund.isEmpty()) {
            drop(server, pos, refund);
        }
    }

    private static void drop(ServerLevel server, BlockPos pos, ItemStack stack) {
        Containers.dropItemStack(server, pos.getX(), pos.getY(), pos.getZ(), stack);
    }

    public ItemStack displayInput() {
        return input;
    }

    public float animationTicks(float partial) {
        return level == null || input.isEmpty() ? 0 : (float) (level.getGameTime() - visualStart) + partial;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("input", ItemStack.OPTIONAL_CODEC, input);
        output.storeNullable("owner", UUIDUtil.CODEC, ownerId);
        output.putInt("elapsed", elapsed);
        output.putBoolean("paid", paid);
    }

    @Override
    protected void loadAdditional(ValueInput data) {
        super.loadAdditional(data);
        input = data.read("input", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        ownerId = data.read("owner", UUIDUtil.CODEC).orElse(null);
        elapsed = data.getIntOr("elapsed", 0);
        paid = data.getBooleanOr("paid", false);
        visualStart = data.getLongOr("visual_start", 0);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (!input.isEmpty() && level != null) {
            tag.store("input", ItemStack.CODEC, registries.createSerializationContext(NbtOps.INSTANCE), input);
            tag.putLong("visual_start", level.getGameTime() - elapsed);
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
