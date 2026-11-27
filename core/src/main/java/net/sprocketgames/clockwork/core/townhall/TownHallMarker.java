package net.sprocketgames.clockwork.core.townhall;

import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.clockwork.core.CoreContent;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public final class TownHallMarker extends BlockEntity {
    private @Nullable UUID owner;
    private @Nullable UUID placingPlayer;

    public TownHallMarker(BlockPos pos, BlockState state) {
        super(CoreContent.TOWN_HALL_MARKER.get(), pos, state);
    }

    public @Nullable UUID owner() {
        return owner;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server && owner != null) {
            ((TownHallBlock) state.getBlock()).clearPlot(server, pos, state);
        }
    }

    void setOwner(UUID owner, UUID placingPlayer) {
        this.owner = owner;
        this.placingPlayer = placingPlayer;
        setChanged();
    }

    @Nullable UUID takePlacingPlayer() {
        var player = placingPlayer;
        placingPlayer = null;
        return player;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("owner", UUIDUtil.CODEC, owner);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
    }
}
