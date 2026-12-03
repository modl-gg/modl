package gg.modl.backend.dashboard.repository;

import static gg.modl.backend.analytics.repository.ReadModelRows.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.analytics.repository.ReadModelRows;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jooq.TableRecord;
import org.junit.jupiter.api.io.TempDir;

class DashboardRepositoryContractTest {
    private static final Instant WEEK_AGO = NOW.minus(Duration.ofDays(7));
    private static final Instant TWO_WEEKS_AGO = NOW.minus(Duration.ofDays(14));
    private static final Instant YESTERDAY = NOW.minus(Duration.ofDays(1));

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void playerAndPunishmentCounts(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayersRecord online = ReadModelRows.player("online", WEEK_AGO);
            online.setIsOnline(true);
            ReadModelRows.insert(database,
                online,
                ReadModelRows.player("offline", TWO_WEEKS_AGO),
                ReadModelRows.player("never-joined", null),
                ReadModelRows.punishment("ended", "offline", 2, null, null, WEEK_AGO, Instant.EPOCH),
                ReadModelRows.punishment("active", "online", 18, null, null, WEEK_AGO, NOW));
            JooqDashboardRepository repository = repository(database);

            assertThat(repository.countPlayers()).isEqualTo(3);
            assertThat(repository.countOnlinePlayers()).isEqualTo(1);
            assertThat(repository.countPlayersFirstJoinedAfter(WEEK_AGO)).isEqualTo(1);
            assertThat(repository.countPlayersFirstJoinedBetween(TWO_WEEKS_AGO, WEEK_AGO)).isEqualTo(1);
            assertThat(repository.countPunishments()).isEqualTo(2);
            assertThat(repository.countOnlineAmong(List.of())).isZero();
        }
    }

    @SqlContractTest
    void onlineLookupsCrossTheInClauseChunkSize(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            List<TableRecord<?>> rows = new ArrayList<>();
            List<String> uuids = new ArrayList<>();
            for (int index = 0; index < 501; index++) {
                PlayersRecord player = ReadModelRows.player("p" + index, null);
                player.setIsOnline(true);
                rows.add(player);
                uuids.add(player.getMinecraftUuid());
            }
            ReadModelRows.insertAll(database, rows);

            assertThat(repository(database).countOnlineAmong(uuids)).isEqualTo(501);
        }
    }

    @SqlContractTest
    void ticketCountsSeparateReportsFromTickets(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReadModelRows.insert(database,
                ReadModelRows.ticket("T-1", "player", "open", WEEK_AGO, NOW),
                ReadModelRows.ticket("T-2", "chat", "unfinished", TWO_WEEKS_AGO, NOW),
                ReadModelRows.ticket("T-3", "support", "open", NOW, NOW),
                ReadModelRows.ticket("T-4", "appeal", "closed", NOW, NOW),
                ReadModelRows.ticket("T-5", "application", "open", NOW, NOW));
            JooqDashboardRepository repository = repository(database);

            assertThat(repository.countTickets()).isEqualTo(5);
            assertThat(repository.countTicketsByStatus(TicketStatus.OPEN)).isEqualTo(3);
            assertThat(repository.countTicketsCreatedAfter(WEEK_AGO)).isEqualTo(4);
            assertThat(repository.countTicketsCreatedBetween(TWO_WEEKS_AGO, WEEK_AGO)).isEqualTo(1);
            assertThat(repository.countUnresolvedReports()).isEqualTo(2);
            assertThat(repository.countUnresolvedTickets()).isEqualTo(1);
        }
    }

    @SqlContractTest
    void recentTicketsAreNewestFirstWithAnIdTieBreak(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            ReadModelRows.insert(database,
                ReadModelRows.ticket("T-old", "support", "open", WEEK_AGO, NOW),
                ReadModelRows.ticket("T-a", "support", "open", YESTERDAY, NOW),
                ReadModelRows.ticket("T-b", "support", "closed", YESTERDAY, NOW),
                ReadModelRows.ticket("T-draft", "support", "unfinished", NOW, NOW));
            JooqDashboardRepository repository = repository(database);

            assertThat(repository.findRecentTickets(2)).extracting(TicketSummary::getId).containsExactly("T-b", "T-a");
            assertThat(repository.findRecentTickets(10)).extracting(TicketSummary::getId).containsExactly("T-b", "T-a", "T-old");
        }
    }

    private static JooqDashboardRepository repository(SqlTestDatabase database) {
        return new JooqDashboardRepository(database.dsl(), database.unitOfWork(), new JooqTicketRepository(
            database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.childRows(), database.jsonColumns()));
    }
}
