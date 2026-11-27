package net.sprocketgames.clockwork.core.animal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.sprocketgames.clockwork.core.CoreContent;
import org.jspecify.annotations.Nullable;

public final class MiniatureAnimalMarker extends BlockEntity {
    private @Nullable AnimalData animal;

    public MiniatureAnimalMarker(BlockPos pos, BlockState state) {
        super(CoreContent.MINIATURE_ANIMAL_MARKER.get(), pos, state);
    }

    public @Nullable AnimalData animal() {
        return animal;
    }

    void setAnimal(AnimalData animal) {
        this.animal = animal;
        setChanged();
        if (level != null) {
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("animal", AnimalData.CODEC, animal);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        animal = input.read("animal", AnimalData.CODEC).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
