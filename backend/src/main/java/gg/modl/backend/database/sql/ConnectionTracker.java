package gg.modl.backend.database.sql;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

@Slf4j
public final class ConnectionTracker {
    private static final String SEALED = "The database connections are closed";

    private final Map<ConnectionRole, AtomicInteger> open = new EnumMap<>(ConnectionRole.class);
    private final Set<Connection> connections = ConcurrentHashMap.newKeySet();
    private final AtomicInteger heldByServer = new AtomicInteger();
    private final AtomicBoolean allClosedFired = new AtomicBoolean();
    private volatile @Nullable Runnable onAllClosed;
    private volatile boolean sealed;
    private volatile boolean closingAll;

    public ConnectionTracker() {
        for (ConnectionRole role : ConnectionRole.values()) {
            open.put(role, new AtomicInteger());
        }
    }

    public DataSource track(DataSource dataSource, ConnectionRole role) {
        return new TrackedDataSource(dataSource, this, role);
    }

    public int openConnections() {
        return heldByServer.get();
    }

    public int openConnections(ConnectionRole role) {
        return counter(role).get();
    }

    Connection open(ConnectionRole role, ConnectionOpening opening) throws SQLException {
        return open(role, opening, proxy -> {
        });
    }

    Connection open(ConnectionRole role, ConnectionOpening opening, Consumer<Connection> onClose) throws SQLException {
        opening(role);
        Connection opened = null;
        Connection tracked = null;
        boolean ready = false;
        try {
            opened = opening.open();
            tracked = ObservedClose.onFirstClose(opened, proxy -> {
                connections.remove(proxy);
                try {
                    onClose.accept(proxy);
                } finally {
                    closed(role);
                }
            });
            if (role != ConnectionRole.LOCK) {
                keep(tracked);
            }
            ready = true;
            return tracked;
        } finally {
            if (!ready) {
                giveUp(role, opened, tracked);
            }
        }
    }

    private void keep(Connection tracked) throws SQLException {
        connections.add(tracked);
        if (closingAll) {
            throw new SQLException(SEALED);
        }
    }

    private void giveUp(ConnectionRole role, @Nullable Connection opened, @Nullable Connection tracked) {
        try {
            if (tracked != null) {
                closeQuietly(tracked);
            } else if (opened != null) {
                closeQuietly(opened);
            }
        } finally {
            if (tracked == null) {
                closed(role);
            }
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException | RuntimeException e) {
            log.debug("A database connection did not close cleanly", e);
        }
    }

    void closeAll() {
        closingAll = true;
        List.copyOf(connections).forEach(ConnectionTracker::closeQuietly);
    }

    private void opening(ConnectionRole role) throws SQLException {
        counter(role).incrementAndGet();
        if (role == ConnectionRole.LOCK) {
            return;
        }
        heldByServer.incrementAndGet();
        if (sealed) {
            closed(role);
            throw new SQLException(SEALED);
        }
    }

    private void closed(ConnectionRole role) {
        counter(role).decrementAndGet();
        if (role != ConnectionRole.LOCK && heldByServer.decrementAndGet() == 0 && sealed) {
            fireAllClosed();
        }
    }

    SealOutcome sealThen(Runnable allClosed) {
        onAllClosed = allClosed;
        sealed = true;
        if (heldByServer.get() == 0 && fireAllClosed()) {
            return SealOutcome.RELEASED_NOW;
        }
        return allClosedFired.get() ? SealOutcome.ALREADY_RELEASED : SealOutcome.WAITING;
    }

    private boolean fireAllClosed() {
        Runnable action = onAllClosed;
        if (action == null || !allClosedFired.compareAndSet(false, true)) {
            return false;
        }
        action.run();
        return true;
    }

    private AtomicInteger counter(ConnectionRole role) {
        AtomicInteger counter = open.get(role);
        if (counter == null) {
            throw new IllegalStateException("Every connection role has a counter from construction, " + role + " has none");
        }
        return counter;
    }
}
