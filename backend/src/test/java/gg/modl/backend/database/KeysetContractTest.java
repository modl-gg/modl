package gg.modl.backend.database;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jooq.Condition;
import org.jooq.Record2;
import org.jooq.SortOrder;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class KeysetContractTest {
    private static final int PAGE_SIZE = 2;
    private static final List<String> IN_ORDER = List.of("b", "d", "a", "c", "e", "f", "g");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void pagesReturnEachRowOnceAndInOrderInBothDirections(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            KernelRows.insertAll(database, List.of(
                createdAfter("a", 1), createdAfter("b", 0), createdAfter("c", 1), createdAfter("d", 0),
                createdAfter("e", 1), createdAfter("f", 1), createdAfter("g", 2)));

            assertThat(walk(database, SortOrder.ASC)).containsExactlyElementsOf(IN_ORDER);
            assertThat(walk(database, SortOrder.DESC)).containsExactlyElementsOf(IN_ORDER.reversed());
        }
    }

    private static List<String> walk(SqlTestDatabase database, SortOrder order) {
        List<String> seen = new ArrayList<>();
        Record2<Instant, String> last = null;
        while (seen.size() <= IN_ORDER.size()) {
            List<Record2<Instant, String>> page = database.dsl().select(PLAYERS.CREATED_AT, PLAYERS.ID).from(PLAYERS)
                .where(beyond(last, order))
                .orderBy(PLAYERS.CREATED_AT.sort(order), PLAYERS.ID.sort(order))
                .limit(PAGE_SIZE)
                .fetch();
            if (page.isEmpty()) {
                return seen;
            }
            page.forEach(row -> seen.add(row.value2()));
            last = page.getLast();
        }
        return seen;
    }

    private static Condition beyond(@Nullable Record2<Instant, String> last, SortOrder order) {
        if (last == null) {
            return DSL.noCondition();
        }
        return order == SortOrder.ASC
            ? Keyset.after(PLAYERS.CREATED_AT, last.value1(), PLAYERS.ID, last.value2())
            : Keyset.before(PLAYERS.CREATED_AT, last.value1(), PLAYERS.ID, last.value2());
    }

    private static PlayersRecord createdAfter(String id, long seconds) {
        PlayersRecord player = KernelRows.player(id);
        player.setCreatedAt(KernelRows.NOW.plusSeconds(seconds));
        return player;
    }
}
