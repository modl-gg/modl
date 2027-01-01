package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.io.TempDir;

class TicketAuthorsUpgradeContractTest {
    private static final String BEFORE = "40";
    private static final String AFTER = "41";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    @SqlContractTest
    void staffMessagesAreLinkedToTheOneStaffMemberWithTheirName(DialectTarget target) throws Exception {
        MigrationSteps steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        steps.execute(
            staff("s1", "Amy"), staff("s2", "\u0416\u0435\u043d\u044f"),
            "INSERT INTO modl_tickets (id, type, status, public_access_key, created_at, updated_at) VALUES ('T-1', 'support', 'open', 'key', "
                + CREATED + ", " + CREATED + ")",
            reply(1, "AMY", true), reply(2, "\u0416\u0435\u043d\u044f", true), reply(3, "Gone", true), reply(4, "Amy", false),
            note(1, "'amy'"), note(2, "'\u0416\u0435\u043d\u044f'"), note(3, "'Gone'"), note(4, "NULL"));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(steps.rows("SELECT seq, author_id FROM modl_ticket_replies WHERE author_id IS NOT NULL ORDER BY seq"))
            .containsExactly("1|s1", "2|s2");
        assertThat(steps.rows("SELECT seq, issuer_id FROM modl_ticket_notes WHERE issuer_id IS NOT NULL ORDER BY seq"))
            .containsExactly("1|s1", "2|s2");
        assertThat(steps.rows("SELECT author_name FROM modl_ticket_replies WHERE seq = 1")).containsExactly("AMY");
    }

    private static String staff(String id, String username) {
        return "INSERT INTO modl_staff (id, email, username, username_lower, created_at, updated_at) VALUES ('" + id + "', '" + id
            + "@example.com', '" + username + "', '" + username.toLowerCase(Locale.ROOT) + "', " + CREATED + ", " + CREATED + ")";
    }

    private static String reply(int seq, String author, boolean staff) {
        return "INSERT INTO modl_ticket_replies (ticket_id, seq, id, content, author_name, author_name_lower, is_staff, created_at) VALUES"
            + " ('T-1', " + seq + ", 'r" + seq + "', 'hi', '" + author + "', '" + author.toLowerCase(Locale.ROOT) + "', " + (staff ? "TRUE" : "FALSE")
            + ", " + CREATED + ")";
    }

    private static String note(int seq, String issuer) {
        return "INSERT INTO modl_ticket_notes (ticket_id, seq, body, issuer_name, created_at) VALUES ('T-1', " + seq + ", 'note', " + issuer
            + ", " + CREATED + ")";
    }
}
