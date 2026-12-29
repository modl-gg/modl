package gg.modl.backend.support.sql;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.unit.WriteAttemptHook;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

public final class RetryInjection implements WriteAttemptHook {
    static final Duration INJECTED_PAUSE = Duration.ofMillis(2);

    private final AtomicInteger injected = new AtomicInteger();

    @Override
    public void beforeCommit(int attempt) {
        if (attempt == 1) {
            injected.incrementAndGet();
            throw new InjectedConflict();
        }
    }

    @Override
    public Duration pauseBeforeRetry(RuntimeException conflict, Duration planned) {
        return conflict instanceof InjectedConflict ? INJECTED_PAUSE : planned;
    }

    public int injected() {
        return injected.get();
    }

    private static final class InjectedConflict extends ConcurrentUpdateException {
        private InjectedConflict() {
            super("Injected conflict to prove the unit is re-executable");
        }
    }
}
