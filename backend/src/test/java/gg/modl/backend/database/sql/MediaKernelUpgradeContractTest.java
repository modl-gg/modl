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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;

class MediaKernelUpgradeContractTest {
    private static final String BEFORE = "25";
    private static final String AFTER = "26";
    private static final int DIGITS_OF_A_MILLION = 6;
    private static final int DIGITS_OF_TEN_THOUSAND = 4;
    private static final int REPLAY_EVERY = 10;
    private static final Duration MIGRATION_BUDGET = Duration.ofSeconds(90);
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    @Tag(SqlContractTest.FULL_SIZE_TAG)
    void aMillionTicketsMoveTheirReplaysAndSharesWithinTheBudget(DialectTarget target) throws Exception {
        assertTicketsMoveTheirReplaysAndShares(target, DIGITS_OF_A_MILLION);
    }

    @SqlContractTest
    void tenThousandTicketsMoveTheirReplaysAndShares(DialectTarget target) throws Exception {
        assertTicketsMoveTheirReplaysAndShares(target, DIGITS_OF_TEN_THOUSAND);
    }

    private void assertTicketsMoveTheirReplaysAndShares(DialectTarget target, int digits) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        seed(digits);

        long started = System.nanoTime();
        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);
        Duration took = Duration.ofNanos(System.nanoTime() - started);

        assertThat(took).isLessThan(MIGRATION_BUDGET);
        assertThat(rows("SELECT COUNT(*) FROM modl_ticket_media")).containsExactly(String.valueOf(powerOfTen(digits) / REPLAY_EVERY));
        assertThat(rows("SELECT ticket_id, media_kind, media_id, attached_at FROM modl_ticket_media WHERE ticket_id = 'T-20'"))
            .containsExactly("T-20|REPLAY|R-20|" + (CREATED + 20));
        assertThat(rows("SELECT COUNT(*) FROM modl_ticket_media WHERE ticket_id = 'T-21'")).containsExactly("0");
        assertThat(rows("SELECT COUNT(*) FROM modl_tickets WHERE replay_url IS NOT NULL"))
            .containsExactly("0");
        assertThat(rows("SELECT id, kind, media_id, token_hash, view_count FROM modl_media_shares ORDER BY id"))
            .containsExactly("S-1|REPLAY|R-1|" + "a".repeat(64) + "|3", "S-2|REPLAY|R-2|" + "b".repeat(64) + "|0");
    }

    private static long powerOfTen(int digits) {
        return Math.round(Math.pow(10, digits));
    }

    private void seed(int digits) throws SQLException {
        String number = IntStream.range(0, digits).mapToObj(digit -> powerOfTen(digit) + " * d" + digit + ".n")
            .collect(Collectors.joining(" + ", "(", ")"));
        String digitTables = IntStream.range(0, digits).mapToObj(digit -> "modl_test_digits d" + digit)
            .collect(Collectors.joining(" CROSS JOIN "));
        List<String> statements = new ArrayList<>();
        statements.add("CREATE TABLE modl_test_digits (n INTEGER NOT NULL PRIMARY KEY)");
        for (int digit = 0; digit < 10; digit++) {
            statements.add("INSERT INTO modl_test_digits (n) VALUES (" + digit + ")");
        }
        statements.add("INSERT INTO modl_tickets (id, type, status, public_access_key, replay_id, replay_url, created_at, updated_at) SELECT "
            + "CONCAT('T-', " + number + "), 'player', 'open', CONCAT('key-', " + number + "), "
            + "CASE WHEN " + number + " % " + REPLAY_EVERY + " = 0 THEN CONCAT('R-', " + number + ") ELSE NULL END, "
            + "CASE WHEN " + number + " % " + REPLAY_EVERY + " = 0 THEN CONCAT('/replay?id=R-', " + number + ") ELSE NULL END, "
            + CREATED + " + " + number + ", " + CREATED + " FROM " + digitTables);
        statements.add("DROP TABLE modl_test_digits");
        statements.add(replay("R-1"));
        statements.add(replay("R-2"));
        statements.add(share("S-1", "R-1", "a", 3));
        statements.add(share("S-2", "R-2", "b", 0));
        execute(statements);
    }

    private static String replay(String id) {
        return "INSERT INTO modl_replays (id, status, created_at) VALUES ('" + id + "', 'COMPLETE', " + CREATED + ")";
    }

    private static String share(String id, String replayId, String hashChar, int views) {
        return "INSERT INTO modl_replay_shares (id, replay_id, token_hash, created_by, created_at, view_count) VALUES ('" + id
            + "', '" + replayId + "', '" + hashChar.repeat(64) + "', 'staff-1', " + CREATED + ", " + views + ")";
    }

    private void execute(List<String> statements) throws SQLException {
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
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                List<String> values = new ArrayList<>();
                for (int column = 1; column <= columns; column++) {
                    values.add(String.valueOf(result.getString(column)));
                }
                rows.add(String.join("|", values));
            }
        }
        return rows;
    }
}
