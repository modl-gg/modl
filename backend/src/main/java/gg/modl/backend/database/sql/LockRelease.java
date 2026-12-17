package gg.modl.backend.database.sql;

import lombok.extern.slf4j.Slf4j;

@Slf4j
final class LockRelease {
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

    SealOutcome releaseNowOrOnceConnectionsClose(Runnable releaseLock) {
        PendingRelease pending = new PendingRelease(releaseLock);
        SealOutcome outcome = tracker.sealThen(pending);
        if (outcome == SealOutcome.WAITING) {
            log.warn("{} database connections are still open, so the database lock stays held until they close",
                tracker.openConnections());
            pending.retainUntilReleased();
        }
        return outcome;
    }

    void releaseDrivers() {
        driverRelease.run();
    }

    private static final class PendingRelease implements Runnable {
        private final Runnable releaseLock;
        private boolean released;
        private boolean retained;

        private PendingRelease(Runnable releaseLock) {
            this.releaseLock = releaseLock;
        }

        @Override
        public void run() {
            synchronized (this) {
                released = true;
                if (retained) {
                    RetainedLocks.forget(this);
                }
            }
            releaseLock.run();
        }

        synchronized void retainUntilReleased() {
            if (!released) {
                RetainedLocks.retain(this);
                retained = true;
            }
        }
    }
}
