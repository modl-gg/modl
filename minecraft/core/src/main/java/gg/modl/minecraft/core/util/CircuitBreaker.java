package gg.modl.minecraft.core.util;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

public final class CircuitBreaker {
    public static final Duration OPEN_WINDOW = Duration.ofSeconds(2);
    private static final int FAILURE_THRESHOLD = 5;

    private enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger failureCount = new AtomicInteger(0);
    private final AtomicLong probeAllowedAtNanos = new AtomicLong(0);
    private final AtomicBoolean probeInFlight = new AtomicBoolean(false);
    private final int failureThreshold;
    private final long openWindowNanos;
    private final LongSupplier nanoClock;

    public CircuitBreaker(int failureThreshold, Duration openWindow, LongSupplier nanoClock) {
        this.failureThreshold = failureThreshold;
        this.openWindowNanos = openWindow.toNanos();
        this.nanoClock = nanoClock;
    }

    public static CircuitBreaker standard(LongSupplier nanoClock) {
        return new CircuitBreaker(FAILURE_THRESHOLD, OPEN_WINDOW, nanoClock);
    }

    public boolean allowRequest() {
        State currentState = state.get();
        if (currentState == State.OPEN) {
            if (openWindowElapsed() && state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
                return probeInFlight.compareAndSet(false, true);
            }
            return false;
        }
        if (currentState == State.HALF_OPEN) {
            return probeInFlight.compareAndSet(false, true);
        }
        return true;
    }

    public void recordSuccess() {
        if (state.get() != State.CLOSED) {
            close();
            return;
        }
        int currentFailures = failureCount.get();
        if (currentFailures > 0) failureCount.set(currentFailures - 1);
    }

    public void recordFailure() {
        int failures = failureCount.incrementAndGet();
        State currentState = state.get();
        if (currentState == State.HALF_OPEN) {
            startOpenWindow();
            if (state.compareAndSet(State.HALF_OPEN, State.OPEN)) probeInFlight.set(false);
        } else if (currentState == State.CLOSED && failures >= failureThreshold) {
            startOpenWindow();
            state.compareAndSet(State.CLOSED, State.OPEN);
        }
    }

    public void releaseProbe() {
        if (state.get() == State.HALF_OPEN) {
            startOpenWindow();
            state.compareAndSet(State.HALF_OPEN, State.OPEN);
        }
        probeInFlight.set(false);
    }

    private boolean openWindowElapsed() {
        return nanoClock.getAsLong() - probeAllowedAtNanos.get() >= 0;
    }

    private void startOpenWindow() {
        probeAllowedAtNanos.set(nanoClock.getAsLong() + openWindowNanos);
    }

    private void close() {
        state.set(State.CLOSED);
        failureCount.set(0);
        probeInFlight.set(false);
    }
}
