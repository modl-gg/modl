package gg.modl.backend.database.sql;

import gg.modl.backend.database.DatabaseDialect;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

interface AdvisoryLockStatements {
    Duration SESSION_TIMEOUT = Duration.ofMinutes(2);

    static AdvisoryLockStatements of(DatabaseDialect dialect, Connection connection) throws SQLException {
        if (dialect.isMysqlFamily()) {
            return MysqlAdvisoryLock.named(sha256(mysqlDatabaseKey(connection)));
        }
        String catalog = String.valueOf(connection.getCatalog());
        return PostgresqlAdvisoryLock.keyed(ByteBuffer.wrap(sha256(catalog + "." + connection.getSchema())).getLong());
    }

    private static String mysqlDatabaseKey(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(DatabaseNameCase.NAMES_QUERY)) {
            if (!result.next()) {
                throw new SQLException("The database did not report its name");
            }
            String database = String.valueOf(result.getString(1));
            return DatabaseNameCase.ignoresCase(result.getInt(2)) ? database.toLowerCase(Locale.ROOT) : database;
        }
    }

    void prepareSession(Connection connection) throws SQLException;

    LockHolder self(Connection connection) throws SQLException;

    boolean tryLock(Connection connection) throws SQLException;

    boolean owns(Connection connection) throws SQLException;

    Optional<LockHolder> holder(Connection connection) throws SQLException;

    default boolean sameSession(LockHolder recorded, LockHolder seen) {
        return recorded.equals(seen);
    }

    void terminate(Connection connection, LockHolder holder) throws SQLException;

    void unlock(Connection connection) throws SQLException;

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
