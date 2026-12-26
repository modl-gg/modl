package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

class StaffAccessUpgradeContractTest {
    private static final String BEFORE = "29";
    private static final String AFTER = "30";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    @SqlContractTest
    void linkedAccountsStayUsableAndOpenInvitationsHaveNoSender(DialectTarget target) throws Exception {
        MigrationSteps steps =
            MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        steps.execute(
            staff("linked", "'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee'"),
            staff("unlinked", "NULL"),
            "INSERT INTO modl_invitations (id, email, role_id, token_hash, expires_at, created_at, updated_at) VALUES "
                + "('invitation', 'new@example.com', 'helper', 'hash', " + CREATED + ", " + CREATED + ", " + CREATED + ")");

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(steps.rows("SELECT id FROM modl_staff WHERE minecraft_link_confirmed")).containsExactly("linked");
        assertThat(steps.rows("SELECT id FROM modl_staff WHERE NOT minecraft_link_confirmed")).containsExactly("unlinked");
        assertThat(steps.rows("SELECT id, invited_by_id FROM modl_invitations")).containsExactly("invitation|null");
    }

    private static String staff(String id, String minecraftUuid) {
        return "INSERT INTO modl_staff (id, email, username, username_lower, role_id, assigned_minecraft_uuid, created_at, updated_at) "
            + "VALUES ('" + id + "', '" + id + "@example.com', '" + id + "', '" + id + "', 'helper', " + minecraftUuid + ", "
            + CREATED + ", " + CREATED + ")";
    }
}
