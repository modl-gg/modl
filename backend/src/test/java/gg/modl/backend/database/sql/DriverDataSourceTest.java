package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.database.DatabaseDialect;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.SQLException;
import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DriverDataSourceTest {
    private static final int LOGIN_SECONDS = 1;
    private static final Duration LOGIN_BOUND = Duration.ofSeconds(5);

    @ParameterizedTest
    @EnumSource(value = DatabaseDialect.class, names = "SQLITE", mode = EnumSource.Mode.EXCLUDE)
    void aServerThatNeverAnswersTheLoginFailsWithinTheLoginTimeout(DatabaseDialect dialect) throws IOException {
        try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            DriverDataSource connections = ExternalSessions.migration(DriverDataSource.of(databaseAt(dialect, silent)), dialect);
            connections.setLoginTimeout(LOGIN_SECONDS);

            long started = System.nanoTime();
            assertThrows(SQLException.class, connections::getConnection);
            Duration failed = Duration.ofNanos(System.nanoTime() - started);

            assertTrue(failed.compareTo(LOGIN_BOUND) < 0, dialect + " took " + failed);
        }
    }

    @ParameterizedTest
    @EnumSource(value = DatabaseDialect.class, names = "SQLITE", mode = EnumSource.Mode.EXCLUDE)
    void theLoginTimeoutDefaultsToTheBoundedDefaultAndKeepsWhatHikariSets(DatabaseDialect dialect) throws IOException {
        try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            DriverDataSource connections = DriverDataSource.of(databaseAt(dialect, silent));
            assertEquals(DriverDataSource.DEFAULT_LOGIN_TIMEOUT.toSeconds(), connections.getLoginTimeout());

            connections.setLoginTimeout(LOGIN_SECONDS);
            assertEquals(LOGIN_SECONDS, connections.getLoginTimeout());

            connections.setLoginTimeout(0);
            assertEquals(DriverDataSource.DEFAULT_LOGIN_TIMEOUT.toSeconds(), connections.getLoginTimeout());
        }
    }

    private static SqlDatabaseProperties databaseAt(DatabaseDialect dialect, ServerSocket server) {
        return new SqlDatabaseProperties(dialect.urlPrefix() + "127.0.0.1:" + server.getLocalPort() + "/modl", "modl", "secret",
            1, null);
    }
}
