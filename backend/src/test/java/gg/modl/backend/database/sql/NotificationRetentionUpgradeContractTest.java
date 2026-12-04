package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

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

class NotificationRetentionUpgradeContractTest {
    private static final String BEFORE = "21";
    private static final String AFTER = "22";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void pendingNotificationsKeepTheirCreationTimeWhenTheStampedExpiryIsDropped(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        execute(
            "INSERT INTO modl_players (id, minecraft_uuid, username, username_lower, created_at) "
                + "VALUES ('player-1', 'uuid-1', 'Player', 'player', " + CREATED + ")",
            notification("first", CREATED),
            notification("second", CREATED + 1000));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(rows("SELECT id, created_at FROM modl_player_notifications ORDER BY created_at, id"))
            .containsExactly("first|" + CREATED, "second|" + (CREATED + 1000));
    }

    private static String notification(String id, long createdAt) {
        return "INSERT INTO modl_player_notifications (player_id, id, payload_json, created_at, expires_at) "
            + "VALUES ('player-1', '" + id + "', '{}', " + createdAt + ", " + (createdAt + 1) + ")";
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
                rows.add(result.getString(1) + "|" + result.getLong(2));
            }
        }
        return rows;
    }
}
