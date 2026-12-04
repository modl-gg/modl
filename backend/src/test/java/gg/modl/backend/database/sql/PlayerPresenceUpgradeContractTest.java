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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class PlayerPresenceUpgradeContractTest {
    private static final String BEFORE_SESSION_OWNER = "14";
    private static final String SESSION_OWNER = "19";
    private static final String AFTER = "20";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();
    private static final long LOGGED_IN = CREATED + 60_000L;
    private static final long LOGGED_OUT = CREATED + 120_000L;

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void playersOnlineWithoutASessionOwnerAreMarkedOfflineAndOwnedSessionsStay(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE_SESSION_OWNER);
        execute(
            player("player-unowned", "00000000-0000-0000-0000-000000000001", true, null),
            player("player-offline", "00000000-0000-0000-0000-000000000002", false, LOGGED_OUT));
        steps.migrateTo(SESSION_OWNER);
        execute(player("player-owned", "00000000-0000-0000-0000-000000000003", true, null),
            "UPDATE modl_players SET session_server_name = 'proxy' WHERE id = 'player-owned'");

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(rows("SELECT id, is_online, last_logout_at FROM modl_players ORDER BY id")).containsExactly(
            "player-offline|false|" + LOGGED_OUT,
            "player-owned|true|null",
            "player-unowned|false|" + LOGGED_IN);
    }

    private static String player(String id, String uuid, boolean online, @Nullable Long loggedOut) {
        return "INSERT INTO modl_players (id, minecraft_uuid, username, username_lower, is_online, last_login_at, last_logout_at,"
            + " created_at) VALUES ('" + id + "', '" + uuid + "', '" + id + "', '" + id + "', " + (online ? "TRUE" : "FALSE")
            + ", " + LOGGED_IN + ", " + loggedOut + ", " + CREATED + ")";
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
                rows.add(result.getString(1) + "|" + result.getBoolean(2) + "|" + result.getString(3));
            }
        }
        return rows;
    }
}
