package gg.modl.backend.database.sql;

import org.jspecify.annotations.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.LongStream;
import javax.sql.DataSource;

final class FakeLockServer {
    static final long OTHER_SESSION = 9_999;

    private static final String OWNERSHIP_QUERY = "SELECT IS_USED_LOCK(?) = CONNECTION_ID()";
    private static final String KILL = "KILL ";
    private static final String DATABASE_NAME_QUERY = "SELECT DATABASE(), @@lower_case_table_names";
    private static final String DATABASE = "modl";
    private static final String UPTIME_QUERY = "SHOW GLOBAL STATUS LIKE 'Uptime'";
    private static final long UPTIME_SECONDS = 600;
    private static final long FIRST_START_SECONDS = 1_800_000_000L;
    private static final long RESTART_GAP_SECONDS = 3_600;

    private final AtomicLong sessions = new AtomicLong();
    private final Set<Long> brokenClients = ConcurrentHashMap.newKeySet();
    private final Map<Long, BlockedCheck> blockedOwnershipChecks = new ConcurrentHashMap<>();
    @Nullable
    private volatile Long holder;
    private final AtomicLong startedSeconds = new AtomicLong(FIRST_START_SECONDS);
    private final AtomicInteger refused = new AtomicInteger();
    private volatile boolean uptimeHidden;
    @Nullable
    private volatile Refusal refusal;
    private volatile Identity identity = new Identity("MySQL", "8.4.3", 8, 4);

    DataSource connections() {
        return proxy(DataSource.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "getConnection" -> open();
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    void refuseConnections(String message, @Nullable String sqlState, int attempts) {
        refusal = new Refusal(message, sqlState, new AtomicInteger(attempts));
    }

    void identifyAs(String product, String version, int major, int minor) {
        identity = new Identity(product, version, major, minor);
    }

    int refusedConnections() {
        return refused.get();
    }

    long openedConnections() {
        return sessions.get();
    }

    @Nullable
    Long holder() {
        return holder;
    }

    void takeLockFor(long session) {
        holder = session;
    }

    void restartWithLockTakenBy(long session) {
        LongStream.rangeClosed(1, sessions.get()).forEach(brokenClients::add);
        startedSeconds.addAndGet(RESTART_GAP_SECONDS);
        holder = session;
    }

    void hideUptime() {
        uptimeHidden = true;
    }

    void breakClientOf(long session) {
        brokenClients.add(session);
    }

    BlockedCheck blockOwnershipChecksOf(long session) {
        BlockedCheck blocked = new BlockedCheck(new CountDownLatch(1), new CountDownLatch(1));
        blockedOwnershipChecks.put(session, blocked);
        return blocked;
    }

    private Connection open() throws SQLException {
        Refusal current = refusal;
        if (current != null && current.remaining().getAndDecrement() > 0) {
            refused.incrementAndGet();
            throw new SQLException(current.message(), current.sqlState());
        }
        return connection(sessions.incrementAndGet());
    }

    private Connection connection(long session) {
        return proxy(Connection.class, (proxy, method, arguments) -> {
            String name = method.getName();
            if (name.equals("close")) {
                if (!brokenClients.contains(session)) {
                    endSession(session);
                }
                return null;
            }
            requireReachable(session);
            return switch (name) {
                case "getCatalog" -> DATABASE;
                case "getMetaData" -> metadata();
                case "createStatement" -> statement(session, null);
                case "prepareStatement" -> statement(session, (String) arguments[0]);
                case "isClosed" -> false;
                default -> throw new UnsupportedOperationException(name);
            };
        });
    }

    private DatabaseMetaData metadata() {
        Identity current = identity;
        return proxy(DatabaseMetaData.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "getDatabaseProductName" -> current.product();
            case "getDatabaseProductVersion" -> current.version();
            case "getDatabaseMajorVersion" -> current.major();
            case "getDatabaseMinorVersion" -> current.minor();
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private Object statement(long session, @Nullable String prepared) {
        Class<?> type = prepared == null ? Statement.class : PreparedStatement.class;
        return proxy(type, (proxy, method, arguments) -> switch (method.getName()) {
            case "setString", "close" -> null;
            case "execute" -> {
                execute(session, (String) arguments[0]);
                yield false;
            }
            case "executeQuery" -> query(session, prepared == null ? (String) arguments[0] : prepared);
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private void execute(long session, String sql) throws SQLException {
        requireReachable(session);
        if (sql.startsWith(KILL)) {
            endSession(Long.parseLong(sql.substring(KILL.length())));
        }
    }

    private ResultSet query(long session, String sql) throws SQLException {
        requireReachable(session);
        return switch (sql) {
            case DATABASE_NAME_QUERY -> databaseName();
            case "SELECT CONNECTION_ID(), UNIX_TIMESTAMP()" -> row(session, now());
            case UPTIME_QUERY -> uptimeHidden ? noRows() : row(null, UPTIME_SECONDS);
            case "SELECT GET_LOCK(?, 0)" -> row(grant(session) ? 1L : 0L);
            case OWNERSHIP_QUERY -> {
                awaitIfBlocked(session);
                requireReachable(session);
                yield row(Long.valueOf(session).equals(holder) ? 1L : 0L);
            }
            case "SELECT IS_USED_LOCK(?), UNIX_TIMESTAMP()" -> row(holder, now());
            case "SELECT RELEASE_LOCK(?)" -> row(release(session) ? 1L : 0L);
            default -> throw new UnsupportedOperationException(sql);
        };
    }

    private long now() {
        return startedSeconds.get() + UPTIME_SECONDS;
    }

    private synchronized boolean grant(long session) {
        if (holder == null || holder == session) {
            holder = session;
            return true;
        }
        return false;
    }

    private synchronized boolean release(long session) {
        if (Long.valueOf(session).equals(holder)) {
            holder = null;
            return true;
        }
        return false;
    }

    private void endSession(long session) {
        release(session);
    }

    private void awaitIfBlocked(long session) throws SQLException {
        BlockedCheck blocked = blockedOwnershipChecks.get(session);
        if (blocked == null) {
            return;
        }
        blocked.entered().countDown();
        try {
            blocked.release().await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException(e);
        }
    }

    private void requireReachable(long session) throws SQLException {
        if (brokenClients.contains(session)) {
            throw new SQLException("Communications link failure");
        }
    }

    private record Refusal(String message, @Nullable String sqlState, AtomicInteger remaining) {
    }

    private record Identity(String product, String version, int major, int minor) {
    }

    record BlockedCheck(CountDownLatch entered, CountDownLatch release) {
    }

    private static ResultSet databaseName() {
        boolean[] consumed = {false};
        return proxy(ResultSet.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "next" -> {
                boolean first = !consumed[0];
                consumed[0] = true;
                yield first;
            }
            case "getString" -> DATABASE;
            case "getInt" -> 0;
            case "close" -> null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static ResultSet row(@Nullable Long value) {
        return row(value, null);
    }

    private static ResultSet row(@Nullable Long value, @Nullable Long second) {
        boolean[] consumed = {false};
        boolean[] lastWasNull = {false};
        return proxy(ResultSet.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "next" -> {
                boolean first = !consumed[0];
                consumed[0] = true;
                yield first;
            }
            case "getLong" -> {
                Long column = (int) arguments[0] == 1 ? value : second;
                lastWasNull[0] = column == null;
                yield column == null ? 0L : column;
            }
            case "getBoolean" -> {
                lastWasNull[0] = value == null;
                yield value != null && value != 0;
            }
            case "wasNull" -> lastWasNull[0];
            case "close" -> null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static ResultSet noRows() {
        return proxy(ResultSet.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "next" -> false;
            case "close" -> null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(FakeLockServer.class.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
