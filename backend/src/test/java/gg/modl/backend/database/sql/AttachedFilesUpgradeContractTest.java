package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

class AttachedFilesUpgradeContractTest {
    private static final String BEFORE = "39";
    private static final String AFTER = "40";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();
    private static final long LATER = CREATED + 60_000L;

    @TempDir
    Path directory;

    @SqlContractTest
    void everyFileAlreadyNamedByATicketOrPunishmentIsLinkedToItAlsoAfterAnInterruptedRun(DialectTarget target) throws Exception {
        MigrationSteps steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        steps.execute(
            file("ticket/form.png", "ticket"), file("ticket/reply.png", "ticket"), file("ticket/quoted.png", "ticket"),
            file("ticket/note.png", "ticket"), file("ticket/unused.png", "ticket"), file("ticket/subject.png", "ticket"), file("appeal/proof.png", "appeal"),
            file("evidence/clip.mp4", "evidence"), file("evidence/reason.png", "evidence"), file("evidence/pardon.png", "evidence"),
             file("article/map.png", "article"),
            ticket("T-1", "'{\"proof\":\"" + url("ticket/form.png") + "\"}'"),
            ticket("T-2", "NULL"),
            "UPDATE modl_tickets SET subject = '" + url("ticket/subject.png") + "' WHERE id = 'T-2'",
            reply(1, "'[x](" + url("ticket/quoted.png") + ") " + url("article/map.png") + "'",
                "'[{\"url\":\"" + url("ticket/reply.png") + "\"}]'", CREATED),
            reply(2, "'https://cdn.example.com/b/modl_instance/ticket/quoted.png'", "NULL", LATER),
            "INSERT INTO modl_ticket_notes (ticket_id, seq, body, attachments_json, created_at) VALUES ('T-2', 1, 'plain', '[{\"url\":\""
                + url("ticket/note.png") + "\"}]', " + CREATED + ")",
            "INSERT INTO modl_players (id, minecraft_uuid, username, username_lower, created_at) VALUES ('p1',"
                + " '00000000-0000-0000-0000-000000000001', 'Player', 'player', " + CREATED + ")",
            "INSERT INTO modl_punishments (id, player_id, type_ordinal, issued_at, enforcement_category, active_until_at, reason) VALUES ('PUN-1',"
                + " 'p1', 2, " + CREATED + ", 'BAN', 0, 'See " + url("evidence/reason.png") + "')",
            "INSERT INTO modl_punishment_modifications (punishment_id, seq, id, type, reason, created_at) VALUES ('PUN-1', 1, 'm1',"
                + " 'MANUAL_PARDON', '" + url("evidence/pardon.png") + "', " + LATER + ")",
            "INSERT INTO modl_punishment_evidence (punishment_id, seq, type, url, uploaded_at) VALUES ('PUN-1', 1, 'file', '"
                + url("evidence/clip.mp4") + "', " + LATER + ")",
            "INSERT INTO modl_punishment_notes (punishment_id, seq, id, body, created_at) VALUES ('PUN-1', 1, 'n1', 'From "
                + url("appeal/proof.png") + "', " + CREATED + ")",
            "INSERT INTO modl_ticket_files (ticket_id, storage_key, attached_at) VALUES ('T-1', 'modl_instance/ticket/quoted.png', "
                + CREATED + ")",
            "INSERT INTO modl_punishment_files (punishment_id, storage_key, attached_at) VALUES ('PUN-1',"
                + " 'modl_instance/evidence/clip.mp4', " + LATER + ")");

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(steps.rows("SELECT ticket_id, storage_key, attached_at FROM modl_ticket_files ORDER BY ticket_id, storage_key"))
            .containsExactly(
                "T-1|modl_instance/article/map.png|" + CREATED,
                "T-1|modl_instance/ticket/form.png|" + CREATED,
                "T-1|modl_instance/ticket/quoted.png|" + LATER,
                "T-1|modl_instance/ticket/reply.png|" + CREATED,
                "T-2|modl_instance/ticket/note.png|" + CREATED,
                "T-2|modl_instance/ticket/subject.png|" + CREATED);
        assertThat(steps.rows("SELECT punishment_id, storage_key, attached_at FROM modl_punishment_files ORDER BY storage_key"))
            .containsExactly(
                "PUN-1|modl_instance/appeal/proof.png|" + CREATED,
                "PUN-1|modl_instance/evidence/clip.mp4|" + LATER,
                "PUN-1|modl_instance/evidence/pardon.png|" + LATER,
                "PUN-1|modl_instance/evidence/reason.png|" + CREATED);
    }

    private static String file(String path, String category) {
        return "INSERT INTO modl_storage_files (storage_key, size_bytes, category, created_at, origin) VALUES ('modl_instance/" + path
            + "', 1, '" + category + "', " + CREATED + ", 'ANONYMOUS')";
    }

    private static String ticket(String id, String formData) {
        return "INSERT INTO modl_tickets (id, type, status, public_access_key, form_data_json, created_at, updated_at) VALUES ('" + id
            + "', 'support', 'open', 'key-" + id + "', " + formData + ", " + CREATED + ", " + CREATED + ")";
    }

    private static String reply(int seq, String content, String attachments, long createdAt) {
        return "INSERT INTO modl_ticket_replies (ticket_id, seq, id, content, attachments_json, created_at) VALUES ('T-1', " + seq
            + ", 'r" + seq + "', " + content + ", " + attachments + ", " + createdAt + ")";
    }

    private static String url(String path) {
        return "/v1/storage/objects/modl_instance/" + path;
    }
}
