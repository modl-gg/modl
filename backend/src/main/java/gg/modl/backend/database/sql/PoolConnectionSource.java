package gg.modl.backend.database.sql;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class PoolConnectionSource implements DataSource {
    static final Duration OPENING_MARGIN = Duration.ofSeconds(2);

    private static final Duration OPENING_POLL = Duration.ofMillis(10);
    private static final String CLOSED = "The connection pool is closed";

    private final DataSource target;
    private final ConnectionTracker tracker;
    private final Set<Connection> open = ConcurrentHashMap.newKeySet();
    private final AtomicInteger opening = new AtomicInteger();
    private volatile boolean closed;

    PoolConnectionSource(DataSource target, ConnectionTracker tracker) {
        this.target = target;
        this.tracker = tracker;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return owned(target::getConnection);
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return owned(() -> target.getConnection(username, password));
    }

    void close() {
        closed = true;
        awaitOpening(openingWait());
        open.forEach(PoolConnectionSource::closeQuietly);
    }

    private Connection owned(ConnectionOpening opener) throws SQLException {
        opening.incrementAndGet();
        try {
            if (closed) {
                throw new SQLException(CLOSED);
            }
            Connection connection = tracker.open(ConnectionRole.POOL, opener, open::remove);
            open.add(connection);
            if (closed) {
                closeQuietly(connection);
                throw new SQLException(CLOSED);
            }
            return connection;
        } finally {
            opening.decrementAndGet();
        }
    }

    private Duration openingWait() {
        try {
            return Duration.ofSeconds(Math.max(0, target.getLoginTimeout())).plus(OPENING_MARGIN);
        } catch (SQLException e) {
            log.debug("The pool's data source did not report its login timeout", e);
            return OPENING_MARGIN;
        }
    }

    private void awaitOpening(Duration wait) {
        long deadline = System.nanoTime() + wait.toNanos();
        while (opening.get() > 0) {
            if (System.nanoTime() >= deadline) {
                log.warn("A database connection was still opening when its pool closed; it is closed once it opens");
                return;
            }
            try {
                Thread.sleep(OPENING_POLL);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException e) {
            log.debug("Could not close a connection of a closed pool", e);
        }
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return target.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        target.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        target.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return target.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return target.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return type.isInstance(this) ? type.cast(this) : target.unwrap(type);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return type.isInstance(this) || target.isWrapperFor(type);
    }
}
