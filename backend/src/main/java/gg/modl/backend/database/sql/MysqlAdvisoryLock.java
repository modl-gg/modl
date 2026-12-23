package gg.modl.backend.database.sql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.Optional;

final class MysqlAdvisoryLock implements AdvisoryLockStatements {
    private static final String LOCK_PREFIX = "modl:";
    private static final int NAME_HEX_CHARACTERS = 32;
    private static final String UPTIME_QUERY = "SHOW GLOBAL STATUS LIKE 'Uptime'";
    private static final int UPTIME_VALUE_COLUMN = 2;
    private static final long MICROS_PER_SECOND = 1_000_000;
    private static final long SERVER_START_TOLERANCE_MICROS = 5 * MICROS_PER_SECOND;
    private static final long UNKNOWN_SERVER_START = 0;

    private final String lockName;

    private MysqlAdvisoryLock(String lockName) {
        this.lockName = lockName;
    }

    static MysqlAdvisoryLock named(byte[] databaseDigest) {
        return new MysqlAdvisoryLock(LOCK_PREFIX + HexFormat.of().formatHex(databaseDigest).substring(0, NAME_HEX_CHARACTERS));
    }

    @Override
    public void prepareSession(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION wait_timeout = " + SESSION_TIMEOUT.toSeconds());
        }
    }

    @Override
    public LockHolder self(Connection connection) throws SQLException {
        long sessionId;
        long now;
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT CONNECTION_ID(), UNIX_TIMESTAMP()")) {
            if (!result.next()) {
                throw new SQLException("The database did not report its connection id");
            }
            sessionId = result.getLong(1);
            now = result.getLong(2);
        }
        return new LockHolder(sessionId, serverStartMicros(connection, now));
    }

    @Override
    public boolean sameSession(LockHolder recorded, LockHolder seen) {
        return recorded.sessionId() == seen.sessionId()
            && Math.abs(recorded.startedMicros() - seen.startedMicros()) <= SERVER_START_TOLERANCE_MICROS;
    }

    @Override
    public boolean tryLock(Connection connection) throws SQLException {
        return queryFlag(connection, "SELECT GET_LOCK(?, 0)");
    }

    @Override
    public boolean owns(Connection connection) throws SQLException {
        return queryFlag(connection, "SELECT IS_USED_LOCK(?) = CONNECTION_ID()");
    }

    @Override
    public Optional<LockHolder> holder(Connection connection) throws SQLException {
        long holder;
        long now;
        try (PreparedStatement statement = connection.prepareStatement("SELECT IS_USED_LOCK(?), UNIX_TIMESTAMP()")) {
            statement.setString(1, lockName);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                holder = result.getLong(1);
                if (result.wasNull()) {
                    return Optional.empty();
                }
                now = result.getLong(2);
            }
        }
        return Optional.of(new LockHolder(holder, serverStartMicros(connection, now)));
    }

    private static long serverStartMicros(Connection connection, long nowSeconds) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(UPTIME_QUERY)) {
            if (!result.next()) {
                return UNKNOWN_SERVER_START;
            }
            return (nowSeconds - result.getLong(UPTIME_VALUE_COLUMN)) * MICROS_PER_SECOND;
        }
    }

    @Override
    public void terminate(Connection connection, LockHolder holder) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("KILL " + holder.sessionId());
        }
    }

    @Override
    public void unlock(Connection connection) throws SQLException {
        queryFlag(connection, "SELECT RELEASE_LOCK(?)");
    }

    private boolean queryFlag(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, lockName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }
}
