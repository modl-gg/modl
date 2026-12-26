package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteConnectionsTest {
    private static final String TEMP_STORE_FILE = "1";

    @TempDir
    Path dataDirectory;

    @Test
    void aMigrationKeepsItsTemporaryFilesInTheDataFolder() throws Exception {
        Path temporary = Files.createDirectories(dataDirectory.resolve("tmp"));
        SqliteConnections connections = new SqliteConnections(dataDirectory.resolve("modl.db"), temporary);
        forgetTheTemporaryDirectoryOfThisProcess(connections);

        try (Connection migration = connections.migration().getConnection()) {
            assertThat(pragma(migration, "temp_store_directory")).isEqualTo(temporary.toString());
            assertThat(pragma(migration, "temp_store")).isEqualTo(TEMP_STORE_FILE);
        }
    }

    private static void forgetTheTemporaryDirectoryOfThisProcess(SqliteConnections connections) throws SQLException {
        try (Connection connection = connections.inspection().getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA temp_store_directory = ''");
        }
    }

    private static String pragma(Connection connection, String name) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet value = statement.executeQuery("PRAGMA " + name)) {
            assertThat(value.next()).isTrue();
            return value.getString(1);
        }
    }
}
