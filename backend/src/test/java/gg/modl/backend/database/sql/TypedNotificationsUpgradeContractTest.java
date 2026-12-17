package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class TypedNotificationsUpgradeContractTest {
    private static final String BEFORE = "22";
    private static final String AFTER = "23";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void storedPayloadsBecomeTypedNotificationsAndUndeliverableOnesAreDropped(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        execute("INSERT INTO modl_players (id, minecraft_uuid, username, username_lower, created_at) "
            + "VALUES ('player-1', 'uuid-1', 'Player', 'player', " + CREATED + ")");
        insertNotifications(
            notification("full", "{\"id\":\"full\",\"type\":\"TICKET_REPLY\",\"message\":\"Staff replied\","
                + "\"timestamp\":1,\"data\":{\"ticketId\":\"T-1\",\"ticketPath\":\"/ticket/T-1\"}}"),
            notification("untyped", "{\"message\":\"Hello\"}"),
            notification("padded", "{\"type\":\"  PLAYER_WARNING \",\"message\":\"Warned\"}"),
            notification("long-type", "{\"type\":\"" + "x".repeat(65) + "\",\"message\":\"Long\"}"),
            notification("numeric-type", "{\"type\":5,\"message\":\"Numeric\"}"),
            notification("listed-data", "{\"type\":\"TICKET_CLOSED\",\"message\":\"Closed\",\"data\":[\"x\"]}"),
            notification("silent", "{\"type\":\"TICKET_REPLY\"}"),
            notification("blank", "{\"type\":\"TICKET_REPLY\",\"message\":\"   \"}"),
            notification("numeric-message", "{\"type\":\"TICKET_REPLY\",\"message\":7}"),
            notification("nul", "{\"type\":\"TICKET_REPLY\",\"message\":\"Nul\\u0000here\","
                + "\"data\":{\"note\":\"a\\u0000b\"}}"),
            notification("escaped-backslash", "{\"message\":\"back\\\\u0000slash\"}"));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(rows()).containsExactly(
            "escaped-backslash|NOTICE|back\\u0000slash|null",
            "full|TICKET_REPLY|Staff replied|{\"ticketId\":\"T-1\",\"ticketPath\":\"/ticket/T-1\"}",
            "listed-data|TICKET_CLOSED|Closed|null",
            "long-type|NOTICE|Long|null",
            "nul|TICKET_REPLY|Nulhere|{\"note\":\"ab\"}",
            "numeric-type|NOTICE|Numeric|null",
            "padded|PLAYER_WARNING|Warned|null",
            "untyped|NOTICE|Hello|null");
    }

    private static String[] notification(String id, String payload) {
        return new String[] {id, payload};
    }

    private void insertNotifications(String[]... notifications) throws SQLException {
        try (Connection connection = steps.connections().getConnection();
             PreparedStatement insert = connection.prepareStatement(
                 "INSERT INTO modl_player_notifications (player_id, id, payload_json, created_at) VALUES ('player-1', ?, ?, ?)")) {
            for (String[] notification : notifications) {
                insert.setString(1, notification[0]);
                insert.setString(2, notification[1]);
                insert.setLong(3, CREATED);
                insert.executeUpdate();
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
        }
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

    private static String withoutNul(String text) {
        return text.replace("\0", "");
    }

    private static String withoutNulEscapes(String json) {
        return json.replace("\\u0000", "");
    }

    private List<String> rows() throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = steps.connections().getConnection(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                 "SELECT id, type, message, data_json FROM modl_player_notifications ORDER BY id")) {
            while (result.next()) {
                String data = result.getString(4);
                rows.add(result.getString(1) + "|" + result.getString(2) + "|" + withoutNul(result.getString(3)) + "|"
                    + (data == null ? "null" : withoutNulEscapes(ApplicationJson.MAPPER.readTree(data).toString())));
            }
        }
        return rows;
    }
}
