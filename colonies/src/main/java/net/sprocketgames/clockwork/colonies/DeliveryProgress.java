package net.sprocketgames.clockwork.colonies;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class DeliveryProgress {
    private static final int STALL_TICKS = 160;
    private static final double MIN_PROGRESS_SQUARED = 0.08 * 0.08;

    private @Nullable Vec3 lastPosition;
    private long lastCheck;
    private long stallAt;

    boolean stalled(Vec3 position, long now) {
        if (lastPosition == null || now - lastCheck > 40 || lastPosition.distanceToSqr(position) >= MIN_PROGRESS_SQUARED) {
            lastPosition = position;
            stallAt = now + STALL_TICKS;
        }
        lastCheck = now;
        return now >= stallAt;
    }

    void reset() {
        lastPosition = null;
    }
}
