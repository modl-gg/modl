package gg.modl.backend.database.selection;

import java.time.Duration;
import java.util.function.LongSupplier;

public final class ArrivalWait {
    static final Duration RETRY = Duration.ofSeconds(5);

    @FunctionalInterface
    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final LongSupplier nanoTime;
    private final Pause pause;
    private final StartupHeartbeat heartbeat;

    ArrivalWait(LongSupplier nanoTime, Pause pause, StartupHeartbeat heartbeat) {
        this.nanoTime = nanoTime;
        this.pause = pause;
        this.heartbeat = heartbeat;
    }

    public static ArrivalWait atStart(StartupHeartbeat heartbeat) {
        return new ArrivalWait(System::nanoTime, Thread::sleep, heartbeat);
    }

    long now() {
        return nanoTime.getAsLong();
    }

    Duration remaining(Duration budget, long started) {
        return budget.minusNanos(nanoTime.getAsLong() - started);
    }

    void pauseWithin(Duration remaining) throws InterruptedException {
        heartbeat.beat();
        pause.sleep(remaining.compareTo(RETRY) < 0 ? remaining : RETRY);
    }
}
