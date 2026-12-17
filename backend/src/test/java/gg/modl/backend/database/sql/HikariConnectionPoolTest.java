package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class HikariConnectionPoolTest {
    private static final Duration AWAIT = Duration.ofSeconds(10);
    private static final Duration STILL_OPENING = Duration.ofMillis(300);
    private static final int POOL_SIZE = 2;

    @TempDir
    Path directory;

    @Test
    void closingThePoolWaitsForAConnectionStillOpeningAndClosesItSoTheInstanceLockIsReleased() throws Exception {
        ConnectionTracker tracker = new ConnectionTracker();
        LockRelease release = new LockRelease(tracker, () -> { });
        FileInstanceLock lock = FileInstanceLock.acquire(databaseDirectory(), release, Duration.ZERO);
        SlowConnections slow = new SlowConnections(sqlite());
        HikariConnectionPool pool = HikariConnectionPool.open("modl-test", tracker.track(slow, ConnectionRole.POOL), POOL_SIZE,
            HikariConnectionPool.NO_MAX_LIFETIME, null, HikariConnectionPool.NO_SETTINGS);
        try {
            try (Connection first = pool.dataSource().getConnection()) {
                pool.dataSource().unwrap(HikariDataSource.class).evictConnection(first);
            }
            slow.awaitHeldConnection();

            CompletableFuture<Boolean> closing = CompletableFuture.supplyAsync(pool::closeIfIdle);
            Thread.sleep(STILL_OPENING.toMillis());
            assertFalse(closing.isDone());
            slow.letHeldConnectionsOpen();

            assertTrue(closing.get(AWAIT.toMillis(), TimeUnit.MILLISECONDS));
            assertEquals(0, tracker.openConnections());
            lock.destroy();
            assertDoesNotThrow(() -> FileInstanceLock.acquire(databaseDirectory(), release, Duration.ZERO).destroy());
        } finally {
            slow.letHeldConnectionsOpen();
            pool.close();
        }
    }

    @Test
    void closingThePoolSourceClosesTheConnectionsItHandedOutAndRefusesNewOnes() throws SQLException {
        ConnectionTracker tracker = new ConnectionTracker();
        PoolConnectionSource source = new PoolConnectionSource(tracker.track(sqlite(), ConnectionRole.POOL), AWAIT);
        Connection leftBehind = source.getConnection();

        source.close();

        assertTrue(leftBehind.isClosed());
        assertThrows(SQLException.class, source::getConnection);
        assertEquals(0, tracker.openConnections());
    }

    private DataSource sqlite() {
        SQLiteDataSource sqlite = new SQLiteDataSource();
        sqlite.setUrl("jdbc:sqlite:" + directory.resolve("pool.db"));
        return sqlite;
    }

    private Path databaseDirectory() {
        return directory.resolve("database");
    }

    private static final class SlowConnections implements DataSource {
        private final DataSource target;
        private final CountDownLatch held = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);
        private final AtomicInteger opened = new AtomicInteger();

        private SlowConnections(DataSource target) {
            this.target = target;
        }

        void awaitHeldConnection() throws InterruptedException {
            assertTrue(held.await(AWAIT.toMillis(), TimeUnit.MILLISECONDS));
        }

        void letHeldConnectionsOpen() {
            released.countDown();
        }

        @Override
        public Connection getConnection() throws SQLException {
            if (opened.incrementAndGet() > 1) {
                held.countDown();
                awaitRelease();
            }
            return target.getConnection();
        }

        private void awaitRelease() throws SQLException {
            try {
                if (!released.await(AWAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new SQLException("The held connection was never released");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SQLException("Interrupted while opening", e);
            }
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public @Nullable PrintWriter getLogWriter() {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) {
        }

        @Override
        public void setLoginTimeout(int seconds) {
        }

        @Override
        public int getLoginTimeout() {
            return 0;
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public <T> T unwrap(Class<T> type) throws SQLException {
            throw new SQLException("Not a wrapper");
        }

        @Override
        public boolean isWrapperFor(Class<?> type) {
            return false;
        }
    }
}
