package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class DatabaseEvictionTest {
    @TempDir
    Path directory;

    @Test
    void aStuckServerGivesUpItsConnectionsAndItsLock() throws SQLException {
        ConnectionTracker tracker = new ConnectionTracker();
        SQLiteDataSource database = new SQLiteDataSource();
        database.setUrl("jdbc:sqlite:" + directory.resolve("modl.db"));
        ConnectionOpening sqlite = database::getConnection;
        Connection stuck = tracker.open(ConnectionRole.POOL, sqlite);
        FileInstanceLock lock = lock(tracker);

        new DatabaseEviction(lock, new RunningStatements(), tracker).evict();

        assertTrue(stuck.isClosed());
        assertThrows(SQLException.class, () -> tracker.open(ConnectionRole.POOL, sqlite));
        lock(new ConnectionTracker()).destroy();
    }

    private FileInstanceLock lock(ConnectionTracker tracker) {
        return FileInstanceLock.acquire(directory, LockRelease.keepingDrivers(tracker), Duration.ZERO);
    }
}
