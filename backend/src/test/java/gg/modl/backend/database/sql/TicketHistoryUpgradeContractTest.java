package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

class TicketHistoryUpgradeContractTest {
    private static final String BEFORE = "14";
    private static final String AFTER = "18";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();
    private static final long UPDATED = CREATED + 3_600_000L;

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void closedTicketsGetTheirCloseTimeAndStaffCloseRepliesBecomeStaffReplies(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        steps.execute(
            ticket("CLOSED-1", "closed"),
            ticket("OPEN-1", "open"),
            reply("CLOSED-1", 1, "reply", true),
            reply("CLOSED-1", 2, "reply", false),
            reply("CLOSED-1", 3, "user", false),
            reply("CLOSED-1", 4, "staff", true));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(steps.rows("SELECT id, closed_at FROM modl_tickets ORDER BY id"))
            .containsExactly("CLOSED-1|" + UPDATED, "OPEN-1|null");
        assertThat(steps.rows("SELECT seq, type FROM modl_ticket_replies ORDER BY seq"))
            .containsExactly("1|staff", "2|reply", "3|user", "4|staff");
    }

    private static String ticket(String id, String status) {
        return "INSERT INTO modl_tickets (id, type, status, public_access_key, created_at, updated_at) VALUES ('" + id
            + "', 'player', '" + status + "', 'key-" + id + "', " + CREATED + ", " + UPDATED + ")";
    }

    private static String reply(String ticketId, int seq, String type, boolean staff) {
        return "INSERT INTO modl_ticket_replies (ticket_id, seq, id, type, is_staff, created_at) VALUES ('" + ticketId + "', "
            + seq + ", '" + ticketId + "-" + seq + "', '" + type + "', " + (staff ? "TRUE" : "FALSE") + ", " + CREATED + ")";
    }
}
