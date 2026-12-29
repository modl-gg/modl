package gg.modl.minecraft.core.embedded;

import gg.modl.update.state.AttemptClock;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

public final class StartupProgress {
    private static final AttemptClock POLICY = AttemptClock.EMBEDDED;

    private final LongSupplier nanoClock;
    private final Runnable onProgress;
    private final AtomicReference<State> state;

    public StartupProgress(LongSupplier nanoClock, Runnable onProgress) {
        this.nanoClock = nanoClock;
        this.onProgress = onProgress;
        this.state = new AtomicReference<>(State.freshAt(nanoClock.getAsLong()));
    }

    public void advance() {
        long now = nowNanos();
        state.updateAndGet(current -> current.hostStepAt(now));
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
        state.updateAndGet(current -> current.hostStepAt(now).waiting(waiting));
        onProgress.run();
    }

    public Reading since(long watchStartNanos) {
        State current = state.get();
        long now = nowNanos();
        long watchedNanos = now - watchStartNanos;
        return new Reading(current, Math.min(now - current.lastProgressNanos, watchedNanos),
                Math.min(now - current.lastHostStepNanos, watchedNanos));
    }

    public long nowNanos() {
        return nanoClock.getAsLong();
    }

    public static final class Reading {
        private final State state;
        private final long idleNanos;
        private final long panelStartNanos;

        private Reading(State state, long idleNanos, long panelStartNanos) {
            this.state = state;
            this.idleNanos = idleNanos;
            this.panelStartNanos = panelStartNanos;
        }

        public long panelStartSeconds() {
            return TimeUnit.NANOSECONDS.toSeconds(panelStartNanos);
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
        private final long lastHostStepNanos;
        private final long budgetSeconds;
        private final boolean waitingForPreviousStart;

        private State(long lastProgressNanos, long lastHostStepNanos, long budgetSeconds, boolean waitingForPreviousStart) {
            this.lastProgressNanos = lastProgressNanos;
            this.lastHostStepNanos = lastHostStepNanos;
            this.budgetSeconds = budgetSeconds;
            this.waitingForPreviousStart = waitingForPreviousStart;
        }

        private static State freshAt(long nanos) {
            return new State(nanos, nanos, 0, false);
        }

        private State progressedAt(long nanos) {
            return new State(nanos, lastHostStepNanos, budgetSeconds, waitingForPreviousStart);
        }

        private State hostStepAt(long nanos) {
            return new State(nanos, nanos, budgetSeconds, waitingForPreviousStart);
        }

        private State asking(long budget) {
            return new State(lastProgressNanos, lastHostStepNanos, budget, waitingForPreviousStart);
        }

        private State waiting(boolean waiting) {
            return new State(lastProgressNanos, lastHostStepNanos, budgetSeconds, waiting);
        }
    }
}
