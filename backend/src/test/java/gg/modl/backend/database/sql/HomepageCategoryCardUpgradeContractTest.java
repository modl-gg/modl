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

class HomepageCategoryCardUpgradeContractTest {
    private static final String BEFORE = "20";
    private static final String AFTER = "21";
    private static final long CREATED = SqlTestDatabase.START.toEpochMilli();

    @TempDir
    Path directory;

    private MigrationSteps steps;

    @SqlContractTest
    void categoryCardsLeftWithoutTheirCategoryAreRemovedAndEveryOtherCardStays(DialectTarget target) throws Exception {
        steps = MigrationSteps.on(target, TestDialects.freshDatabase(target), new DataDirectoryProperties(directory.toString()));
        steps.migrateTo(BEFORE);
        execute(
            "INSERT INTO modl_knowledgebase_categories (id, name, slug, ordinal, is_visible, created_at, updated_at)"
                + " VALUES ('rules', 'Rules', 'rules', 0, TRUE, " + CREATED + ", " + CREATED + ")",
            card("category-kept", "category_dropdown", null, "rules"),
            card("category-orphaned", "category_dropdown", null, null),
            card("link-kept", "url", "/appeal", null));

        assertThat(steps.migrateTo(AFTER)).isEqualTo(AFTER);

        assertThat(rows("SELECT id, category_id FROM modl_homepage_cards ORDER BY id"))
            .containsExactly("category-kept|rules", "link-kept|null");
    }

    private static String card(String id, String actionType, @Nullable String url, @Nullable String categoryId) {
        return "INSERT INTO modl_homepage_cards (id, title, action_type, action_url, category_id, ordinal, is_enabled, created_at,"
            + " updated_at) VALUES ('" + id + "', '" + id + "', '" + actionType + "', " + quoted(url) + ", " + quoted(categoryId)
            + ", 0, TRUE, " + CREATED + ", " + CREATED + ")";
    }

    private static String quoted(@Nullable String value) {
        return value == null ? "NULL" : "'" + value + "'";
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
                rows.add(result.getString(1) + "|" + result.getString(2));
            }
        }
        return rows;
    }
}
