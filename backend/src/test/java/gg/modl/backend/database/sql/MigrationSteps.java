package gg.modl.backend.database.sql;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.support.sql.DialectTarget;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.sqlite.SQLiteDataSource;

public final class MigrationSteps {
    private final DatabaseDialect dialect;
    private final DataSource connections;

    private MigrationSteps(DatabaseDialect dialect, DataSource connections) {
        this.dialect = dialect;
        this.connections = connections;
    }

    public static MigrationSteps on(DialectTarget target, SqlDatabaseProperties database, DataDirectoryProperties dataDirectory)
        throws IOException {
        ConnectionTracker tracker = new ConnectionTracker();
        if (!target.isSqlite()) {
            return new MigrationSteps(target.dialect(), new ExternalDatabaseConnections(database, tracker).migration());
        }
        Path temporary = dataDirectory.temporary().resolve("sqlite");
        Path databaseDirectory = Files.createDirectories(dataDirectory.database());
        return new MigrationSteps(target.dialect(),
            SqliteDatabaseConnections.prepare(databaseDirectory, temporary, temporary, tracker, new OperatorNotice()).migration());
    }

    public static String newestVersion() {
        MigrationInfo[] migrations = DatabaseMigration.configure(DatabaseDialect.SQLITE, new SQLiteDataSource(),
            MigrationSteps.class.getClassLoader()).load().info().all();
        return migrations[migrations.length - 1].getVersion().getVersion();
    }

    public DataSource connections() {
        return connections;
    }

    List<String> pendingVersions() {
        return Arrays.stream(flyway().load().info().pending())
            .map(migration -> migration.getVersion().getVersion())
            .toList();
    }

    public String migrateTo(String version) {
        return DatabaseMigration.migrate(dialect, flyway().target(version).load()).schemaVersion();
    }

    void execute(String... statements) throws SQLException {
        try (Connection connection = connections.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
        }
    }

    List<String> rows(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = connections.getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                List<String> values = new ArrayList<>();
                for (int column = 1; column <= columns; column++) {
                    values.add(String.valueOf(result.getString(column)));
                }
                rows.add(String.join("|", values));
            }
        }
        return rows;
    }

    private FluentConfiguration flyway() {
        return DatabaseMigration.configure(dialect, connections, MigrationSteps.class.getClassLoader());
    }
}
