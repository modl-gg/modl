package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

class TicketReplayUrlUpgradeContractTest {
    private static final String BEFORE = "14";
    private static final String AFTER = "35";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();
    private static final long NOTED = CREATED + 60_000L;

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void aReplayLinkThatIsNoReplayOfThisInstallationBecomesTheLastStaffNoteOfItsTicket(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        steps.execute(
            "INSERT INTO modl_replays (id, status, created_at) VALUES ('replay-1', 'COMPLETE', " + CREATED + ")",
            ticket("BLANK", "NULL", "' '"),
            ticket("ID-BACKED", "'replay-1'", "'https://panel.example.com/replay?id=replay-1'"),
            ticket("ID-ONLY", "'replay-2'", "'replay-2'"),
            ticket("NONE", "NULL", "NULL"),
            ticket("OTHER-SITE", "'7'", "'https://clips.example.com/watch?id=7'"),
            ticket("OTHER-REPLAY", "'abc'", "'https://replays.example.com/replay?id=abc'"),
            ticket("URL-NOTED", "NULL", "'https://clips.example.com/b'"),
            ticket("URL-ONLY", "NULL", "'https://clips.example.com/a'"),
            note("URL-NOTED", 1, "first"),
            note("URL-NOTED", 4, "second"),
            note("NONE", 1, "unrelated"));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(steps.rows("SELECT ticket_id, seq, body, issuer_name, created_at FROM modl_ticket_notes ORDER BY ticket_id, seq"))
            .containsExactly(
                "NONE|1|unrelated|Moderator|" + NOTED,
                "OTHER-REPLAY|1|Replay: https://replays.example.com/replay?id=abc|null|" + CREATED,
                "OTHER-SITE|1|Replay: https://clips.example.com/watch?id=7|null|" + CREATED,
                "URL-NOTED|1|first|Moderator|" + NOTED,
                "URL-NOTED|4|second|Moderator|" + NOTED,
                "URL-NOTED|5|Replay: https://clips.example.com/b|null|" + CREATED,
                "URL-ONLY|1|Replay: https://clips.example.com/a|null|" + CREATED);
        assertThat(steps.rows("SELECT media_id FROM modl_ticket_media WHERE ticket_id IN ('ID-BACKED', 'ID-ONLY') ORDER BY ticket_id"))
            .containsExactly("replay-1", "replay-2");
    }

    private static String ticket(String id, String replayId, String replayUrl) {
        return "INSERT INTO modl_tickets (id, type, status, public_access_key, replay_id, replay_url, created_at, updated_at) VALUES ('"
            + id + "', 'player', 'open', 'key-" + id + "', " + replayId + ", " + replayUrl + ", " + CREATED + ", " + CREATED + ")";
    }

    private static String note(String ticketId, int seq, String body) {
        return "INSERT INTO modl_ticket_notes (ticket_id, seq, body, issuer_name, created_at) VALUES ('" + ticketId + "', " + seq + ", '"
            + body + "', 'Moderator', " + NOTED + ")";
    }
}
