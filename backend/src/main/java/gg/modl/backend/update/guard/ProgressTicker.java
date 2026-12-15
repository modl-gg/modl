package gg.modl.backend.update.guard;

import gg.modl.backend.infrastructure.scheduling.RepeatingTasks;
import gg.modl.backend.infrastructure.startup.AttemptProgress;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

final class ProgressTicker implements AutoCloseable {
    static final Duration INTERVAL = Duration.ofSeconds(10);
    static final Duration BUDGET = Duration.ofSeconds(60);

    private final ScheduledExecutorService timer;

    private ProgressTicker(ScheduledExecutorService timer) {
        this.timer = timer;
    }

    static ProgressTicker start(AttemptProgress progress, Duration limit, String threadName) {
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        });
        LongSupplier clock = System::nanoTime;
        long stopAt = clock.getAsLong() + limit.toNanos();
        progress.report(BUDGET);
        RepeatingTasks.atFixedRate(timer, () -> {
            if (clock.getAsLong() - stopAt < 0) {
                progress.report(BUDGET);
            } else {
                timer.shutdown();
            }
        }, INTERVAL.toSeconds(), INTERVAL.toSeconds(), TimeUnit.SECONDS);
        return new ProgressTicker(timer);
    }

    @Override
    public void close() {
        timer.shutdownNow();
    }
}
