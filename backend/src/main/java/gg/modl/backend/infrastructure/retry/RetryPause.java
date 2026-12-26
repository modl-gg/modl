package gg.modl.backend.infrastructure.retry;

import java.time.Duration;
import java.util.function.BooleanSupplier;

@FunctionalInterface
public interface RetryPause {
    Duration SLICE = Duration.ofSeconds(1);

    void pause(Duration delay, BooleanSupplier stopRequested) throws InterruptedException;

    default boolean waited(Duration delay, BooleanSupplier stopRequested) {
        try {
            pause(delay, stopRequested);
            return !stopRequested.getAsBoolean();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static RetryPause sleeping() {
        return (delay, stopRequested) -> {
            long deadline = System.nanoTime() + delay.toNanos();
            long remaining = delay.toNanos();
            while (remaining > 0 && !stopRequested.getAsBoolean()) {
                Thread.sleep(Duration.ofNanos(Math.min(remaining, SLICE.toNanos())));
                remaining = deadline - System.nanoTime();
            }
        };
    }
}
