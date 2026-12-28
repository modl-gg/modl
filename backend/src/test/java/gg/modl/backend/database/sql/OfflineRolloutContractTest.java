package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

class OfflineRolloutContractTest {
    private static final String BEFORE_THE_ROLLOUT = "36";
    private static final String WITH_THE_ROLLOUT = "37";

    @TempDir
    Path directory;

    @SqlContractTest
    void aRolloutIsEndedAndAnOlderSchemaHasNone(DialectTarget target) throws Exception {
        SqlDatabaseProperties database = TestDialects.freshDatabase(target);
        DataDirectoryProperties data = new DataDirectoryProperties(directory.toString());
        MigrationSteps steps = MigrationSteps.on(target, database, data);
        steps.migrateTo(BEFORE_THE_ROLLOUT);
        steps.execute("INSERT INTO modl_instance_state (id, last_run_version, version_changed_at, checks_enabled, include_prereleases,"
            + " check_failures) VALUES (1, '3.0.0', 0, TRUE, FALSE, 0)");
        assertThat(end(database, data)).isNull();

        steps.migrateTo(WITH_THE_ROLLOUT);
        assertThat(end(database, data)).isNull();
        steps.execute("UPDATE modl_instance_state SET rollout_version = '3.1.0', rollout_release_json = '{}', rollout_started_at = 5,"
            + " rollout_restarting = TRUE, rollout_continued = TRUE, server_update_attempt = 4");

        assertThat(end(database, data)).isEqualTo("3.1.0");
        assertThat(steps.rows("SELECT COUNT(*) FROM modl_instance_state WHERE rollout_version IS NULL AND rollout_release_json IS NULL"
            + " AND rollout_started_at IS NULL AND rollout_restarting = FALSE AND rollout_continued = FALSE AND server_update_attempt = 4")).containsExactly("1");
    }

    private static String end(SqlDatabaseProperties database, DataDirectoryProperties data) {
        try (LockedDatabase locked = LockedDatabase.lock(database, data)) {
            return locked.endServerRollout().orElse(null);
        }
    }
}
