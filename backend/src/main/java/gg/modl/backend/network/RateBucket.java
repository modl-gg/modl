package gg.modl.backend.network;

import java.time.Clock;

final class RateBucket {
    private final int perSecond;
    private final Clock clock;
    private double tokens;
    private long refilledAt;

    RateBucket(int perSecond, Clock clock) {
        this.perSecond = perSecond;
        this.clock = clock;
        this.tokens = perSecond;
        this.refilledAt = clock.millis();
    }

    synchronized boolean tryAcquire() {
        long now = clock.millis();
        long elapsed = Math.max(0, now - refilledAt);
        tokens = Math.min(perSecond, tokens + elapsed * perSecond / 1000.0);
        refilledAt = now;
        if (tokens < 1) {
            return false;
        }
        tokens -= 1;
        return true;
    }
}
