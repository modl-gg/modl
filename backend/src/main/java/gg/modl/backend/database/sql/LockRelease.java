package gg.modl.backend.database.sql;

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

    boolean connectionsClosed() {
        return tracker.openConnections() == 0;
    }

    int openConnections() {
        return tracker.openConnections();
    }

    void releaseDrivers() {
        driverRelease.run();
    }
}
