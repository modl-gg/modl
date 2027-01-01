package gg.modl.backend.database.sql;

import java.time.Duration;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DatabaseEviction {
    private static final Duration CANCEL_TIME = Duration.ofSeconds(5);

    private final InstanceLock lock;
    private final RunningStatements running;
    private final ConnectionTracker tracker;

    public void evict() {
        lock.destroy();
        running.cancelAll(CANCEL_TIME);
        tracker.closeAll();
    }
}
