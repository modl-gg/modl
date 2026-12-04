package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.TestDialects;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;

class PrivilegeProbeTest {
    private static final String MYSQL_SERVER_WIDE_PRIVILEGES = "SELECT privilege_type FROM information_schema.user_privileges"
        + " WHERE privilege_type <> 'USAGE'";
    private static final String POSTGRESQL_ROLE_ATTRIBUTES = "SELECT rolname FROM pg_roles WHERE rolname = current_user"
        + " AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)";
    private static final String EVERY_PRIVILEGE_BUT_INDEX = "SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, REFERENCES";

    private final RunningStatements running = new RunningStatements();

    @AfterEach
    void stopStatements() {
        running.close();
    }

    @ExternalDialectTest
    void theTestDatabasesAreUsedWithoutServerWidePrivileges(DialectTarget target) throws Exception {
        SqlDatabaseProperties external = TestDialects.freshDatabase(target);

        try (Connection connection = ConnectionCheck.connect(external)) {
            String query = target.dialect().isMysqlFamily() ? MYSQL_SERVER_WIDE_PRIVILEGES : POSTGRESQL_ROLE_ATTRIBUTES;
            assertThat(strings(connection, query)).isEmpty();
        }
    }

    @ExternalDialectTest
    void theDocumentedPrivilegesAreEnough(DialectTarget target) throws Exception {
        SqlDatabaseProperties external = TestDialects.freshDatabase(target);

        try (Connection connection = ConnectionCheck.connect(external)) {
            assertThat(probe(target).missing(connection)).isEmpty();
        }
        assertThat(tables(external, target.dialect())).isEmpty();
    }

    @ExternalDialectTest
    void aMissingPrivilegeIsReportedAndTheProbeLeavesNothingBehind(DialectTarget target) throws Exception {
        SqlDatabaseProperties external = TestDialects.freshDatabase(target);
        String user = "modl_limited_" + HexFormat.of().formatHex(randomBytes());
        SqlDatabaseProperties limited = TestDialects.signedInAsNewUser(target, external, user);
        try {
            if (target.dialect().isMysqlFamily()) {
                TestDialects.execute(target, "GRANT " + EVERY_PRIVILEGE_BUT_INDEX + " ON " + TestDialects.databaseName(external)
                    + ".* TO '" + user + "'@'%'");
            }

            try (Connection connection = ConnectionCheck.connect(limited)) {
                assertThat(probe(target).missing(connection))
                    .containsExactly(target.dialect().isMysqlFamily() ? "INDEX" : "CREATE");
            }
        } finally {
            TestDialects.dropUser(target, user);
        }
        assertThat(tables(external, target.dialect())).isEmpty();
    }

    private PrivilegeProbe probe(DialectTarget target) {
        return new PrivilegeProbe(new SqlStatements(running), target.dialect());
    }

    private static Set<String> tables(SqlDatabaseProperties database, DatabaseDialect dialect) throws Exception {
        try (Connection connection = ConnectionCheck.connect(database)) {
            return SchemaCatalog.allTableNames(connection, dialect);
        }
    }

    private static List<String> strings(Connection connection, String sql) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                values.add(rows.getString(1));
            }
        }
        return values;
    }

    private static byte[] randomBytes() {
        byte[] bytes = new byte[4];
        ThreadLocalRandom.current().nextBytes(bytes);
        return bytes;
    }
}
