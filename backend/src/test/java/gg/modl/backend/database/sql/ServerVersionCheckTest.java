package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.sql.ServerVersionCheck.Kind;
import gg.modl.backend.database.sql.ServerVersionCheck.Problem;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ServerVersionCheckTest {

    @Test
    void aServerOfTheOtherKindIsNamed() throws SQLException {
        assertThat(problem(DatabaseDialect.MYSQL, "MySQL", "5.5.5-10.11.8-MariaDB", 10, 11))
            .contains(new Problem(Kind.WRONG_KIND, "This is a MariaDB server; choose MariaDB"));
        assertThat(problem(DatabaseDialect.MARIADB, "MySQL", "8.4.3", 8, 4))
            .contains(new Problem(Kind.WRONG_KIND, "This is not a MariaDB server; choose MySQL"));
    }

    @ParameterizedTest
    @CsvSource({
        "MYSQL, MySQL, 8.0.36, 8, 0, MySQL 8.0 is older than 8.4",
        "MARIADB, MariaDB, 10.6.18-MariaDB, 10, 6, MariaDB 10.6 is older than 10.11",
        "POSTGRESQL, PostgreSQL, 14.12, 14, 12, PostgreSQL 14.12 is older than 15.0"
    })
    void anOlderServerIsToldApart(DatabaseDialect dialect, String product, String version, int major, int minor, String text)
        throws SQLException {
        assertThat(problem(dialect, product, version, major, minor)).contains(new Problem(Kind.OLDER, text));
    }

    @ParameterizedTest
    @CsvSource({
        "MYSQL, MySQL, 8.4.0, 8, 4",
        "MYSQL, MySQL, 9.1.0, 9, 1",
        "MARIADB, MariaDB, 11.4.2-MariaDB, 11, 4",
        "POSTGRESQL, PostgreSQL, 15.0, 15, 0"
    })
    void aSupportedServerHasNoProblem(DatabaseDialect dialect, String product, String version, int major, int minor)
        throws SQLException {
        assertThat(problem(dialect, product, version, major, minor)).isEmpty();
    }

    private static Optional<Problem> problem(DatabaseDialect dialect, String product, String version, int major, int minor)
        throws SQLException {
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(metadata.getDatabaseProductName()).thenReturn(product);
        when(metadata.getDatabaseProductVersion()).thenReturn(version);
        when(metadata.getDatabaseMajorVersion()).thenReturn(major);
        when(metadata.getDatabaseMinorVersion()).thenReturn(minor);
        return ServerVersionCheck.problem(dialect, metadata);
    }
}
