package gg.modl.backend.network;

import java.time.Clock;

final class RateBucket {
    private final int perSecond;
    private final int burst;
    private final Clock clock;
    private double tokens;
    private long refilledAt;

    RateBucket(int perSecond, Clock clock) {
        this(perSecond, perSecond, clock);
    }

    RateBucket(int perSecond, int burst, Clock clock) {
        this.perSecond = perSecond;
        this.burst = Math.max(perSecond, burst);
        this.clock = clock;
        this.tokens = this.burst;
        this.refilledAt = clock.millis();
    }

    synchronized boolean tryAcquire() {
        long now = clock.millis();
        long elapsed = Math.max(0, now - refilledAt);
        tokens = Math.min(burst, tokens + elapsed * perSecond / 1000.0);
        refilledAt = now;
        if (tokens < 1) {
            return false;
        }
        tokens -= 1;
        return true;
    }
}
