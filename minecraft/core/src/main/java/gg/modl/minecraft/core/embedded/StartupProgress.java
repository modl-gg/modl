package gg.modl.minecraft.core.embedded;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

public final class StartupProgress {
    public static final long STALL_TIMEOUT_SECONDS = 180;

    private final LongSupplier nanoClock;
    private final AtomicLong lastAdvanceNanos;
    private volatile long stallTimeoutSeconds = STALL_TIMEOUT_SECONDS;
    private volatile boolean updating;
    private volatile boolean waitingForPreviousStart;
    private volatile Runnable heartbeat = StartupProgress::nobody;

    public StartupProgress() {
        this(System::nanoTime);
    }

    public StartupProgress(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
        this.lastAdvanceNanos = new AtomicLong(nanoClock.getAsLong());
    }

    public void advance() {
        lastAdvanceNanos.set(nanoClock.getAsLong());
        heartbeat.run();
    }

    public void report(long budgetSeconds) {
        stallTimeoutSeconds = Math.max(STALL_TIMEOUT_SECONDS, budgetSeconds);
        advance();
    }

    public void beginStart() {
        heartbeat = StartupProgress::nobody;
        updating = false;
        waitingForPreviousStart = false;
        stallTimeoutSeconds = STALL_TIMEOUT_SECONDS;
        advance();
    }

    public void attemptingUpdate() {
        updating = true;
    }

    public void waitingForPreviousStart(boolean waiting) {
        waitingForPreviousStart = waiting;
        advance();
    }

    void forwardTo(Runnable holder) {
        heartbeat = holder;
    }

    public long stallTimeoutSeconds() {
        return stallTimeoutSeconds;
    }

    public boolean updating() {
        return updating;
    }

    public boolean waitingForPreviousStart() {
        return waitingForPreviousStart;
    }

    public long idleNanosSince(long startNanos) {
        long now = nanoClock.getAsLong();
        return Math.min(now - lastAdvanceNanos.get(), now - startNanos);
    }

    public long nowNanos() {
        return nanoClock.getAsLong();
    }

    private static void nobody() {
    }
}
