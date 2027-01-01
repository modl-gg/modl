package gg.modl.backend.infrastructure.scheduling;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class EnduringLoop {
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(1);

    private EnduringLoop() {
    }

    public static void run(BooleanSupplier running, Turn turn) {
        while (running.getAsBoolean()) {
            try {
                takeTurn(turn);
            } catch (InterruptedException stopping) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static void takeTurn(Turn turn) throws InterruptedException {
        try {
            turn.take();
        } catch (RuntimeException | Error failed) {
            report(failed);
            Thread.sleep(PAUSE_AFTER_FAILURE);
        }
    }

    private static void report(Throwable failed) {
        try {
            log.error("{} failed and continues", Thread.currentThread().getName(), failed);
        } catch (Error unreportable) {
            failed.addSuppressed(unreportable);
        }
    }

    @FunctionalInterface
    public interface Turn {
        void take() throws InterruptedException;
    }
}
