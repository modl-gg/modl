package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.data.TicketCategory;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class JooqWatchCriteriaRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START.plus(Duration.ofDays(30));
    private static final String FIRST = "00000000-0000-4000-8000-000000000001";
    private static final String SECOND = "00000000-0000-4000-8000-000000000002";
    private static final String THIRD = "00000000-0000-4000-8000-000000000003";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aPlayerIsRepeatedlyReportedOnlyByDistinctReporters(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqWatchCriteriaRepository repository = new JooqWatchCriteriaRepository(database.dsl());
            report(database, "t1", TicketCategory.PLAYER, FIRST, SECOND, NOW.minusSeconds(60));
            report(database, "t2", TicketCategory.CHAT, FIRST, THIRD, NOW.minusSeconds(30));
            report(database, "t3", TicketCategory.PLAYER, SECOND, FIRST, NOW.minusSeconds(20));
            report(database, "t4", TicketCategory.PLAYER, SECOND, FIRST, NOW.minusSeconds(10));
            report(database, "t5", TicketCategory.PLAYER, THIRD, FIRST, NOW.minusSeconds(7_200));
            report(database, "t6", TicketCategory.PLAYER, THIRD, SECOND, NOW.minusSeconds(5));

            assertThat(repository.findRepeatedlyReported(NOW.minusSeconds(3_600), 2, 10)).containsExactly(FIRST);
            assertThat(repository.findRepeatedlyReported(NOW.minusSeconds(10_000), 2, 10)).containsExactly(THIRD, FIRST);
            assertThat(repository.findRepeatedlyReported(NOW.minusSeconds(10_000), 2, 1)).containsExactly(THIRD);
        }
    }

    @SqlContractTest
    void onlyMutesThatRanAndEndedRecentlyCount(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqWatchCriteriaRepository repository = new JooqWatchCriteriaRepository(database.dsl());
            Map<String, String> ids = players(database, NOW.minus(Duration.ofDays(20)));
            punish(database, "p1", required(ids, FIRST), ResolvedCategory.MUTE, NOW.minus(Duration.ofDays(1)), NOW.minus(Duration.ofDays(9)));
            punish(database, "p2", required(ids, FIRST), ResolvedCategory.MUTE, NOW.minus(Duration.ofDays(3)), NOW.minus(Duration.ofDays(9)));
            punish(database, "p3", required(ids, SECOND), ResolvedCategory.BAN, NOW.minus(Duration.ofDays(1)), NOW.minus(Duration.ofDays(9)));
            punish(database, "p4", required(ids, SECOND), ResolvedCategory.MUTE, NOW.plus(Duration.ofDays(1)), NOW.minus(Duration.ofDays(9)));
            punish(database, "p5", required(ids, SECOND), ResolvedCategory.MUTE, NOW.minus(Duration.ofDays(1)), null);
            punish(database, "p6", required(ids, THIRD), ResolvedCategory.MUTE, NOW.minus(Duration.ofDays(8)), NOW.minus(Duration.ofDays(9)));

            assertThat(repository.findRecentlyMuted(NOW.minus(Duration.ofDays(7)), NOW, 10)).containsExactly(FIRST);
        }
    }

    @SqlContractTest
    void newPlayersAreFoundByTheirFirstJoin(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqWatchCriteriaRepository repository = new JooqWatchCriteriaRepository(database.dsl());
            PlayerRepository players = PlayerRepositories.on(database).players();
            database.unitOfWork().write(() -> {
                players.recordLogin(new LoginUpdate(FIRST, "First", "203.0.113.7", null, "hub", "skin", NOW.minusSeconds(60), Presence.OPEN));
                players.recordLogin(new LoginUpdate(SECOND, "Second", "203.0.113.8", null, "hub", "skin", NOW.minusSeconds(7_200),
                    Presence.OPEN));
            });

            assertThat(repository.findNewPlayers(NOW.minusSeconds(3_600), 10)).containsExactly(FIRST);
        }
    }

    private static Map<String, String> players(SqlTestDatabase database, Instant joinedAt) {
        PlayerRepository players = PlayerRepositories.on(database).players();
        return database.unitOfWork().write(() -> players.findOrCreateIdsByMinecraftUuid(
            Map.of(FIRST, "First", SECOND, "Second", THIRD, "Third"), joinedAt));
    }

    private static String required(Map<String, String> ids, String uuid) {
        return Objects.requireNonNull(ids.get(uuid));
    }

    private static void report(SqlTestDatabase database, String ticketId, TicketCategory category, String reported, String reporter,
                               Instant createdAt) {
        database.unitOfWork().write(() -> database.dsl().insertInto(TICKETS)
            .set(TICKETS.ID, ticketId)
            .set(TICKETS.TYPE, category.getId())
            .set(TICKETS.STATUS, "open")
            .set(TICKETS.PRIORITY, "normal")
            .set(TICKETS.PUBLIC_ACCESS_KEY, "key-" + ticketId)
            .set(TICKETS.REPORTED_PLAYER_UUID, reported)
            .set(TICKETS.CREATOR_UUID, reporter)
            .set(TICKETS.CREATED_AT, createdAt)
            .set(TICKETS.UPDATED_AT, createdAt)
            .execute());
    }

    private static void punish(SqlTestDatabase database, String id, String playerId, ResolvedCategory category, Instant activeUntil,
                               @Nullable Instant startedAt) {
        database.unitOfWork().write(() -> database.dsl().insertInto(PUNISHMENTS)
            .set(PUNISHMENTS.ID, id)
            .set(PUNISHMENTS.PLAYER_ID, playerId)
            .set(PUNISHMENTS.TYPE_ORDINAL, 1)
            .set(PUNISHMENTS.ISSUED_AT, NOW.minus(Duration.ofDays(9)))
            .set(PUNISHMENTS.STARTED_AT, startedAt)
            .set(PUNISHMENTS.ENFORCEMENT_CATEGORY, category.name())
            .set(PUNISHMENTS.ACTIVE_UNTIL_AT, activeUntil)
            .execute());
    }
}
