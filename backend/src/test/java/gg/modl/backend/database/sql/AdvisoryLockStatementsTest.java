package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.DatabaseDialect;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AdvisoryLockStatementsTest {
    private static final int EXACT_NAMES = 0;
    private static final int LOWERCASE_NAMES = 1;
    private static final int CASE_PRESERVING_NAMES = 2;

    @Test
    void caseVariantsOfOneDatabaseShareTheLockWhenTheServerIgnoresNameCase() throws Exception {
        assertThat(lockName(DatabaseDialect.MYSQL, "Modl", LOWERCASE_NAMES))
            .isEqualTo(lockName(DatabaseDialect.MYSQL, "modl", LOWERCASE_NAMES));
        assertThat(lockName(DatabaseDialect.MARIADB, "MODL", CASE_PRESERVING_NAMES))
            .isEqualTo(lockName(DatabaseDialect.MARIADB, "modl", CASE_PRESERVING_NAMES));
    }

    @Test
    void caseVariantsAreDifferentDatabasesWhenTheServerComparesNamesExactly() throws Exception {
        assertThat(lockName(DatabaseDialect.MYSQL, "Modl", EXACT_NAMES))
            .isNotEqualTo(lockName(DatabaseDialect.MYSQL, "modl", EXACT_NAMES));
    }

    @Test
    void aLowercaseDatabaseKeepsTheLockNameOfEarlierVersions() throws Exception {
        String earlier = "modl:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest("modl".getBytes(StandardCharsets.UTF_8))).substring(0, 32);

        assertThat(lockName(DatabaseDialect.MYSQL, "modl", EXACT_NAMES)).isEqualTo(earlier);
        assertThat(lockName(DatabaseDialect.MYSQL, "Modl", LOWERCASE_NAMES)).isEqualTo(earlier);
    }

    private static String lockName(DatabaseDialect dialect, String database, int lowerCaseTableNames) throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet names = mock(ResultSet.class);
        PreparedStatement lockQuery = mock(PreparedStatement.class);
        ResultSet lockResult = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT DATABASE(), @@lower_case_table_names")).thenReturn(names);
        when(names.next()).thenReturn(true);
        when(names.getString(1)).thenReturn(database);
        when(names.getInt(2)).thenReturn(lowerCaseTableNames);
        when(connection.prepareStatement(anyString())).thenReturn(lockQuery);
        when(lockQuery.executeQuery()).thenReturn(lockResult);

        AdvisoryLockStatements.of(dialect, connection).tryLock(connection);

        ArgumentCaptor<String> name = ArgumentCaptor.forClass(String.class);
        verify(lockQuery).setString(eq(1), name.capture());
        return name.getValue();
    }
}
