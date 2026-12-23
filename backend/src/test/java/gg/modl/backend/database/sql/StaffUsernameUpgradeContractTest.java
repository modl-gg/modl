package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class StaffUsernameUpgradeContractTest {
    private static final String BEFORE = "23";
    private static final String AFTER = "24";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void namesThatDifferOnlyByCaseKeepTheOldestAndNumberTheOthersWithAFreeNumber(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        execute(
            staff("staff-c", "Bob", CREATED + 2),
            staff("staff-a", "bob", CREATED),
            staff("staff-b", "BOB", CREATED + 1),
            staff("staff-d", "bob_2", CREATED + 3),
            staff("staff-e", " Alice ", CREATED),
            staff("staff-f", "Zoë", CREATED),
            staff("staff-g", "Eve", CREATED + 1),
            staff("staff-h", "eve", CREATED),
            staff("staff-i", "eve_2", CREATED),
            staff("staff-j", "EVE_3", CREATED),
            "INSERT INTO modl_tickets (id, type, status, public_access_key, created_at, updated_at) VALUES ('ticket-1', 'support', 'open', 'key', "
                + CREATED + ", " + CREATED + ")",
            "INSERT INTO modl_staff_ticket_subscriptions (staff_id, ticket_id, subscribed_at) VALUES ('staff-b', 'ticket-1', " + CREATED + ")");

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(rows("SELECT id, username, username_lower FROM modl_staff ORDER BY id")).containsExactly(
            "staff-a|bob|bob",
            "staff-b|BOB_4|bob_4",
            "staff-c|Bob_3|bob_3",
            "staff-d|bob_2|bob_2",
            "staff-e|Alice|alice",
            "staff-f|Zoë|zoë",
            "staff-g|Eve_staff-g|eve_staff-g",
            "staff-h|eve|eve",
            "staff-i|eve_2|eve_2",
            "staff-j|EVE_3|eve_3");
        assertThat(rows("SELECT staff_id, ticket_id, subscribed_at FROM modl_staff_ticket_subscriptions"))
            .containsExactly("staff-b|ticket-1|" + CREATED);
        assertThatThrownBy(() -> execute("INSERT INTO modl_staff (id, email, username, username_lower, created_at, updated_at)"
            + " VALUES ('staff-z', 'staff-z@example.com', 'ALICE', 'alice', " + CREATED + ", " + CREATED + ")"))
            .isInstanceOf(SQLException.class);
    }

    private static String staff(String id, String username, long createdAt) {
        return "INSERT INTO modl_staff (id, email, username, created_at, updated_at) VALUES ('" + id + "', '" + id
            + "@example.com', '" + username + "', " + createdAt + ", " + createdAt + ")";
    }

    private void execute(String... statements) throws SQLException {
        try (Connection connection = steps.connections().getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
        }
    }

    private List<String> rows(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = steps.connections().getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                rows.add(result.getString(1) + "|" + result.getString(2) + "|" + result.getString(3));
            }
        }
        return rows;
    }
}
