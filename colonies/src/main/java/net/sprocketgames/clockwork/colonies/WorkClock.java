package net.sprocketgames.clockwork.colonies;

final class WorkClock {
    private long lastActiveTick = Long.MIN_VALUE;
    private double remaining;

    void start(long now, int ticks) {
        remaining = ticks;
        lastActiveTick = now;
    }

    double remaining() { return remaining; }

    boolean nearlyDone() {
        return remaining <= 1;
    }

    boolean active(long now) {
        return remaining > 0 && lastActiveTick == now - 1;
    }

    boolean advance(long now, double speed) {
        if (active(now)) {
            remaining = Math.max(0, remaining - speed);
        }
        lastActiveTick = now;
        return remaining == 0;
    }

    void resume(long now) { lastActiveTick = now; }

    void pause() {
        lastActiveTick = Long.MIN_VALUE;
    }
}
