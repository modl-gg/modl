package gg.modl.minecraft.core.embedded;

import gg.modl.update.AttemptClock;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

public final class StartupProgress {
    private static final AttemptClock POLICY = AttemptClock.EMBEDDED;

    private final LongSupplier nanoClock;
    private final Runnable onProgress;
    private final AtomicReference<State> state;

    public StartupProgress() {
        this(System::nanoTime);
    }

    public StartupProgress(LongSupplier nanoClock) {
        this(nanoClock, StartupProgress::nobody);
    }

    public StartupProgress(LongSupplier nanoClock, Runnable onProgress) {
        this.nanoClock = nanoClock;
        this.onProgress = onProgress;
        this.state = new AtomicReference<>(State.freshAt(nanoClock.getAsLong()));
    }

    public void advance() {
        long now = nowNanos();
        state.updateAndGet(current -> current.progressedAt(now));
        onProgress.run();
    }

    public void report(long budgetSeconds) {
        long now = nowNanos();
        state.updateAndGet(current -> current.progressedAt(now).asking(budgetSeconds));
        onProgress.run();
    }

    public void beginStart() {
        state.set(State.freshAt(nowNanos()));
    }

    public void waitingForPreviousStart(boolean waiting) {
        long now = nowNanos();
        state.updateAndGet(current -> current.progressedAt(now).waiting(waiting));
        onProgress.run();
    }

    public Reading since(long watchStartNanos) {
        State current = state.get();
        return new Reading(current, idleNanos(current, watchStartNanos, nowNanos()));
    }

    public long nowNanos() {
        return nanoClock.getAsLong();
    }

    private static long idleNanos(State current, long startNanos, long now) {
        return Math.min(now - current.lastProgressNanos, now - startNanos);
    }

    private static void nobody() {
    }

    public static final class Reading {
        private final State state;
        private final long idleNanos;

        private Reading(State state, long idleNanos) {
            this.state = state;
            this.idleNanos = idleNanos;
        }

        public long idleSeconds() {
            return TimeUnit.NANOSECONDS.toSeconds(idleNanos);
        }

        public long windowSeconds() {
            return POLICY.windowSeconds(state.budgetSeconds);
        }

        public boolean stalled() {
            return !state.waitingForPreviousStart && POLICY.stalled(TimeUnit.NANOSECONDS.toMillis(idleNanos), state.budgetSeconds);
        }
    }

    private static final class State {
        private final long lastProgressNanos;
        private final long budgetSeconds;
        private final boolean waitingForPreviousStart;

        private State(long lastProgressNanos, long budgetSeconds, boolean waitingForPreviousStart) {
            this.lastProgressNanos = lastProgressNanos;
            this.budgetSeconds = budgetSeconds;
            this.waitingForPreviousStart = waitingForPreviousStart;
        }

        private static State freshAt(long nanos) {
            return new State(nanos, 0, false);
        }

        private State progressedAt(long nanos) {
            return new State(nanos, budgetSeconds, waitingForPreviousStart);
        }

        private State asking(long budget) {
            return new State(lastProgressNanos, budget, waitingForPreviousStart);
        }

        private State waiting(boolean waiting) {
            return new State(lastProgressNanos, budgetSeconds, waiting);
        }
    }
}
