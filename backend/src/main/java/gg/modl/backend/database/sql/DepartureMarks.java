package gg.modl.backend.database.sql;

import static gg.modl.backend.database.jooq.Tables.DATABASE_DEPARTURE;

import gg.modl.backend.database.DatabaseDialect;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import javax.sql.DataSource;

public final class DepartureMarks {
    private static final String TABLE = DATABASE_DEPARTURE.getName();
    public static final int ROW_ID = 1;

    private DepartureMarks() {
    }

    public static Optional<DatabaseDeparture> read(DataSource connections, DatabaseDialect dialect) {
        try (Connection connection = connections.getConnection()) {
            return read(connection, dialect);
        } catch (SQLException e) {
            throw new IllegalStateException("The database could not be checked for an earlier move", e);
        }
    }

    public static Optional<MissingCopy> missingCopy(DataSource connections, DatabaseDialect dialect, Predicate<String> thisMove) {
        try (Connection connection = connections.getConnection()) {
            return missingCopy(connection, dialect, thisMove);
        } catch (SQLException e) {
            throw new IllegalStateException("The database could not be checked for the copy of this move", e);
        }
    }

    public static void clear(DataSource connections, DatabaseDialect dialect) {
        try (Connection connection = connections.getConnection()) {
            delete(connection, dialect);
        } catch (SQLException e) {
            throw new IllegalStateException("The record of an earlier database move could not be removed", e);
        }
    }

    public static boolean isMarkTable(String tableName) {
        return TABLE.equals(tableName);
    }

    static void clearIfPresent(Connection connection, DatabaseDialect dialect) throws SQLException {
        if (SchemaCatalog.allTableNames(connection, dialect).contains(TABLE)) {
            delete(connection, dialect);
        }
    }

    private static void delete(Connection connection, DatabaseDialect dialect) throws SQLException {
        JooqConfiguration.unlistened(connection, dialect).deleteFrom(DATABASE_DEPARTURE).where(DATABASE_DEPARTURE.ID.eq(ROW_ID)).execute();
        if (!connection.getAutoCommit()) {
            connection.commit();
        }
    }

    static Optional<MissingCopy> missingCopy(Connection connection, DatabaseDialect dialect, Predicate<String> thisMove)
        throws SQLException {
        Set<String> tables = SchemaCatalog.allTableNames(connection, dialect);
        if (!tables.contains(ModlSchema.HISTORY_TABLE)) {
            return Optional.of(MissingCopy.NO_MODL_TABLES);
        }
        Optional<DatabaseDeparture> departure = tables.contains(TABLE) ? mark(connection, dialect) : Optional.empty();
        if (departure.isEmpty()) {
            return Optional.of(MissingCopy.NO_MOVE_RECORD);
        }
        return thisMove.test(departure.get().moveToken()) ? Optional.empty() : Optional.of(MissingCopy.ANOTHER_MOVE);
    }

    static Optional<DatabaseDeparture> read(Connection connection, DatabaseDialect dialect) throws SQLException {
        if (!SchemaCatalog.allTableNames(connection, dialect).contains(TABLE)) {
            return Optional.empty();
        }
        return mark(connection, dialect);
    }

    private static Optional<DatabaseDeparture> mark(Connection connection, DatabaseDialect dialect) {
        return JooqConfiguration.unlistened(connection, dialect)
            .select(DATABASE_DEPARTURE.MOVE_TOKEN, DATABASE_DEPARTURE.MOVED_TO, DATABASE_DEPARTURE.MOVED_AT)
            .from(DATABASE_DEPARTURE)
            .where(DATABASE_DEPARTURE.ID.eq(ROW_ID))
            .fetchOptional(row -> new DatabaseDeparture(row.value1(), row.value2(), row.value3()));
    }
}
