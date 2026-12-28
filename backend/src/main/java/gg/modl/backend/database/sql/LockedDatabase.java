package gg.modl.backend.database.sql;

import gg.modl.backend.database.DataDirectoryProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import javax.sql.DataSource;

public final class LockedDatabase implements AutoCloseable {
    private static final Duration FILE_LOCK_WAIT = Duration.ZERO;
    private static final String LOCK_REMEDY = "The database could not be locked for this command. Stop the modl server that uses"
        + " it, then run the command again. (";
    private static final String CONNECT = "connect to the database";
    private static final AdvisoryInstanceLock.Timing COMMAND_LOCK_TIMING = shortWait(true);
    private static final AdvisoryInstanceLock.Timing BESIDE_SERVER_LOCK_TIMING = shortWait(false);

    private final OfflineDatabase database;
    private final InstanceLock lock;

    private LockedDatabase(OfflineDatabase database, InstanceLock lock) {
        this.database = database;
        this.lock = lock;
    }

    public static LockedDatabase lock(SqlDatabaseProperties database, DataDirectoryProperties dataDirectory) {
        return lock(database, dataDirectory, LockedDatabase.class.getClassLoader());
    }

    static LockedDatabase lock(SqlDatabaseProperties database, DataDirectoryProperties dataDirectory, ClassLoader migrations) {
        return lockForCommand(database, dataDirectory, migrations, EnumSet.of(ServerVersionCheck.Kind.WRONG_KIND));
    }

    public static LockedDatabase lockCopyTarget(SqlDatabaseProperties database, DataDirectoryProperties dataDirectory) {
        return lockForCommand(database, dataDirectory, LockedDatabase.class.getClassLoader(),
            EnumSet.allOf(ServerVersionCheck.Kind.class));
    }

    private static LockedDatabase lockForCommand(SqlDatabaseProperties database, DataDirectoryProperties dataDirectory,
                                                 ClassLoader migrations, Set<ServerVersionCheck.Kind> refused) {
        OfflineDatabase offline = OfflineDatabase.open(database, dataDirectory, migrations);
        return locked(offline, new LockRelease(offline.access().tracker(), LockedDatabase.class.getClassLoader()),
            COMMAND_LOCK_TIMING, refused);
    }

    static LockedDatabase lockBesideRunningServer(SqlDatabaseProperties database, DataDirectoryProperties dataDirectory) {
        OfflineDatabase offline = OfflineDatabase.open(database, dataDirectory, LockedDatabase.class.getClassLoader());
        return locked(offline, LockRelease.keepingDrivers(offline.access().tracker()), BESIDE_SERVER_LOCK_TIMING,
            EnumSet.noneOf(ServerVersionCheck.Kind.class));
    }

    private static LockedDatabase locked(OfflineDatabase offline, LockRelease release, AdvisoryInstanceLock.Timing timing,
                                         Set<ServerVersionCheck.Kind> refused) {
        try {
            return new LockedDatabase(offline, acquire(offline.access(), release, timing, refused));
        } catch (RuntimeException e) {
            offline.close();
            throw e;
        }
    }

    public BackupSource source() {
        return database.source();
    }

    public RestoreTarget target() {
        return database.access().restoreTarget();
    }

    public boolean recordAuditEntry(String source, String description, Instant at) {
        return OfflineAuditEntry.record(database.access(), source, description, at);
    }

    public Optional<String> endServerRollout() {
        return OfflineRollout.end(database.access());
    }

    @Override
    public void close() {
        try {
            database.close();
        } finally {
            lock.destroy();
        }
    }

    DatabaseAccess access() {
        return database.access();
    }

    private static AdvisoryInstanceLock.Timing shortWait(boolean announcesWait) {
        AdvisoryInstanceLock.Timing standard = AdvisoryInstanceLock.Timing.DEFAULT;
        return new AdvisoryInstanceLock.Timing(Duration.ofSeconds(2), Duration.ofMillis(250), standard.unreachableBudget(),
            standard.heartbeatInterval(), announcesWait, standard.releaseWait());
    }

    private static InstanceLock acquire(DatabaseAccess access, LockRelease release, AdvisoryInstanceLock.Timing timing,
                                        Set<ServerVersionCheck.Kind> refused) {
        SqlDatabaseProperties database = access.database();
        try {
            if (!database.dialect().isExternal()) {
                return FileInstanceLock.acquire(access.dataDirectory().database(), release, FILE_LOCK_WAIT);
            }
            requireUsable(access, refused);
            return AdvisoryInstanceLock.acquire(database.dialect(),
                ExternalDatabaseConnections.lockConnections(database, access.tracker()), access.fence(), access.notice(),
                release, timing, LockSessionCheck.NONE);
        } catch (InstanceLockHeldException e) {
            throw new DatabaseInUseException(LOCK_REMEDY + e.getMessage() + ")", e);
        } catch (DatabaseUnreachableException e) {
            throw DatabaseToolException.failedTo(CONNECT, e.failure());
        } catch (IllegalStateException e) {
            throw new DatabaseToolException(LOCK_REMEDY + e.getMessage() + ")", e);
        }
    }

    private static void requireUsable(DatabaseAccess access, Set<ServerVersionCheck.Kind> refused) {
        SqlDatabaseProperties database = access.database();
        DataSource connections = access.tracked(ExternalSessions.migration(DriverDataSource.of(database), database.dialect()));
        try (Connection connection = connections.getConnection()) {
            access.statements().number(connection, "SELECT 1");
            Optional<ServerVersionCheck.Problem> problem = ServerVersionCheck.problem(database.dialect(), connection.getMetaData())
                .filter(found -> refused.contains(found.kind()));
            if (problem.isPresent()) {
                throw new DatabaseToolException(problem.get().text() + remedy(problem.get().kind()));
            }
        } catch (SQLException e) {
            throw DatabaseToolException.failedTo(CONNECT, e);
        }
    }

    private static String remedy(ServerVersionCheck.Kind kind) {
        return switch (kind) {
            case WRONG_KIND -> ". Correct the JDBC URL.";
            case OLDER -> ". Upgrade the database server, then run the command again.";
        };
    }
}
