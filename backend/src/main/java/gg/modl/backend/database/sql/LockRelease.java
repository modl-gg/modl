package gg.modl.backend.database.sql;

import gg.modl.backend.infrastructure.scheduling.RepeatingTasks;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class LockRelease {
    static final Duration RECHECK_INTERVAL = Duration.ofSeconds(1);

    private final ConnectionTracker tracker;
    private final Runnable driverRelease;

    LockRelease(ConnectionTracker tracker, ClassLoader serverClassLoader) {
        this(tracker, () -> JdbcDrivers.releaseLoadedBy(serverClassLoader));
    }

    LockRelease(ConnectionTracker tracker, Runnable driverRelease) {
        this.tracker = tracker;
        this.driverRelease = driverRelease;
    }

    static LockRelease keepingDrivers(ConnectionTracker tracker) {
        return new LockRelease(tracker, () -> {
        });
    }

    boolean releaseNowOrOnceConnectionsClose(Runnable releaseLock) {
        if (connectionsClosed()) {
            releaseLock.run();
            return true;
        }
        log.warn("{} database connections are still open, so the database lock stays held until they close",
            tracker.openConnections());
        ScheduledExecutorService recheck = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "modl-db-lock-release");
            thread.setDaemon(true);
            return thread;
        });
        long interval = RECHECK_INTERVAL.toNanos();
        RepeatingTasks.withFixedDelay(recheck, () -> {
            if (connectionsClosed()) {
                recheck.shutdown();
                releaseLock.run();
            }
        }, interval, interval, TimeUnit.NANOSECONDS);
        return false;
    }

    void releaseDrivers() {
        driverRelease.run();
    }

    private boolean connectionsClosed() {
        return tracker.openConnections() == 0;
    }
}
