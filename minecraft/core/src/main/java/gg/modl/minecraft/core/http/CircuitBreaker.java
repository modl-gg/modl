package gg.modl.minecraft.core.http;

import java.time.Duration;
import java.util.function.LongSupplier;

public final class CircuitBreaker {
    public static final Duration OPEN_WINDOW = Duration.ofSeconds(2);
    private static final int FAILURE_THRESHOLD = 5;

    private enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long openWindowNanos;
    private final LongSupplier nanoClock;
    private State state = State.CLOSED;
    private int failureCount;
    private long probeAllowedAtNanos;

    public CircuitBreaker(int failureThreshold, Duration openWindow, LongSupplier nanoClock) {
        this.failureThreshold = failureThreshold;
        this.openWindowNanos = openWindow.toNanos();
        this.nanoClock = nanoClock;
    }

    public static CircuitBreaker standard(LongSupplier nanoClock) {
        return new CircuitBreaker(FAILURE_THRESHOLD, OPEN_WINDOW, nanoClock);
    }

    public synchronized boolean allowRequest() {
        if (state == State.CLOSED) return true;
        if (state == State.HALF_OPEN || nanoClock.getAsLong() - probeAllowedAtNanos < 0) return false;
        state = State.HALF_OPEN;
        return true;
    }

    public synchronized void recordSuccess() {
        if (state == State.CLOSED) {
            if (failureCount > 0) failureCount--;
            return;
        }
        state = State.CLOSED;
        failureCount = 0;
    }

    public synchronized void recordFailure() {
        if (state == State.HALF_OPEN) {
            open();
        } else if (state == State.CLOSED && ++failureCount >= failureThreshold) {
            open();
        }
    }

    public synchronized void releaseProbe() {
        if (state == State.HALF_OPEN) open();
    }

    private void open() {
        state = State.OPEN;
        probeAllowedAtNanos = nanoClock.getAsLong() + openWindowNanos;
    }
}
