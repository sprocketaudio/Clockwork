package net.sprocketgames.clockwork.colonies;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record WorkplaceProgressView(int level, long experience, int nextThreshold) {
    static final StreamCodec<RegistryFriendlyByteBuf, WorkplaceProgressView> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WorkplaceProgressView::level,
            ByteBufCodecs.VAR_LONG, WorkplaceProgressView::experience,
            ByteBufCodecs.VAR_INT, WorkplaceProgressView::nextThreshold, WorkplaceProgressView::new);

    public boolean isMaxLevel() {
        return nextThreshold == 0;
    }

    public boolean isReady() {
        return !isMaxLevel() && experience >= nextThreshold;
    }

    public double progress() {
        return isMaxLevel() ? 1.0 : Math.clamp(experience / (double) nextThreshold, 0, 1);
    }
}
