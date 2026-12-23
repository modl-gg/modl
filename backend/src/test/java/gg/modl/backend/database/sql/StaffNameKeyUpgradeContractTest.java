package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.staff.data.StaffNameKey;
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

class StaffNameKeyUpgradeContractTest {
    private static final String BEFORE = "24";
    private static final String AFTER = "25";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();
    private static final String UNICODE_NAME = "ZOË Mod";
    private static final String UNICODE_LOWERED = "zoë mod";

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void issuerAndAuthorKeysFoldOnlyAsciiLetters(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        execute(
            "INSERT INTO modl_players (id, minecraft_uuid, username, username_lower, created_at) "
                + "VALUES ('player-1', 'uuid-1', 'Player', 'player', " + CREATED + ")",
            punishment("punish-1", "'" + UNICODE_NAME + "'", "'" + UNICODE_LOWERED + "'"),
            punishment("punish-2", "'Bob'", "'bob'"),
            punishment("punish-3", "NULL", "NULL"),
            "INSERT INTO modl_tickets (id, type, status, public_access_key, created_at, updated_at) VALUES ('ticket-1', 'support', 'open', 'key', "
                + CREATED + ", " + CREATED + ")",
            reply(1, "'" + UNICODE_NAME + "'", "'" + UNICODE_LOWERED + "'"),
            reply(2, "'Eve'", "'eve'"),
            reply(3, "NULL", "NULL"));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        String unicodeKey = StaffNameKey.of(UNICODE_NAME);
        assertThat(rows("SELECT id, issuer_name_lower FROM modl_punishments ORDER BY id"))
            .containsExactly("punish-1|" + unicodeKey, "punish-2|bob", "punish-3|null");
        assertThat(rows("SELECT id, author_name_lower FROM modl_ticket_replies ORDER BY seq"))
            .containsExactly("reply-1|" + unicodeKey, "reply-2|eve", "reply-3|null");
    }

    private static String punishment(String id, String issuerName, String issuerNameLower) {
        return "INSERT INTO modl_punishments (id, player_id, type_ordinal, issuer_name, issuer_name_lower, issued_at, enforcement_category, "
            + "active_until_at) VALUES ('" + id + "', 'player-1', 2, " + issuerName + ", " + issuerNameLower + ", " + CREATED
            + ", 'BAN', " + CREATED + ")";
    }

    private static String reply(int seq, String authorName, String authorNameLower) {
        return "INSERT INTO modl_ticket_replies (ticket_id, seq, id, author_name, author_name_lower, is_staff, created_at) VALUES ('ticket-1', "
            + seq + ", 'reply-" + seq + "', " + authorName + ", " + authorNameLower + ", TRUE, " + CREATED + ")";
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
                rows.add(result.getString(1) + "|" + result.getString(2));
            }
        }
        return rows;
    }
}
