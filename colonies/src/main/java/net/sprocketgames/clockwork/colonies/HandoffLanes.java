package net.sprocketgames.clockwork.colonies;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Short-lived reservations shared by pickup and supply journeys. */
final class HandoffLanes {
    private static final int HOLD_TICKS = 24;
    private final @Nullable Claim[] claims = new Claim[2];

    boolean available(UUID worker, int lane, long now) {
        var claim = claims[lane];
        return claim == null || claim.until <= now || claim.worker.equals(worker);
    }

    boolean heldBy(UUID worker, int lane, long now) {
        var claim = claims[lane];
        return claim != null && claim.until > now && claim.worker.equals(worker);
    }

    void claim(UUID worker, int lane, long now) {
        int other = 1 - lane;
        if (heldBy(worker, other, now)) claims[other] = null;
        claims[lane] = new Claim(worker, now + HOLD_TICKS);
    }

    private record Claim(UUID worker, long until) {}
}
