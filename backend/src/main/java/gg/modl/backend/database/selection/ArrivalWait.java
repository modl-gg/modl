package gg.modl.backend.database.selection;

import gg.modl.backend.infrastructure.startup.AttemptProgress;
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
    private final AttemptProgress progress;

    ArrivalWait(LongSupplier nanoTime, Pause pause, AttemptProgress progress) {
        this.nanoTime = nanoTime;
        this.pause = pause;
        this.progress = progress;
    }

    public static ArrivalWait atStart(AttemptProgress progress) {
        return new ArrivalWait(System::nanoTime, Thread::sleep, progress);
    }

    long now() {
        return nanoTime.getAsLong();
    }

    Duration remaining(Duration budget, long started) {
        return budget.minusNanos(nanoTime.getAsLong() - started);
    }

    void pauseWithin(Duration remaining) throws InterruptedException {
        Duration nap = remaining.compareTo(RETRY) < 0 ? remaining : RETRY;
        progress.report(nap.plus(RETRY));
        pause.sleep(nap);
    }
}
