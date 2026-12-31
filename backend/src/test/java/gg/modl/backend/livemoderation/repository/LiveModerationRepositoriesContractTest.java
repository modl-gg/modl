package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.AUTOMOD_TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.repository.TicketSearchFilter;
import gg.modl.backend.ticket.repository.TicketSortOption;
import gg.modl.backend.ticket.repository.TicketSummary;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;

class LiveModerationRepositoriesContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final int LONGEST_EVIDENCE_LINES = 120;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void anOpenAutomodTicketIsFoundPerPlayerAndTargetUntilItsTicketCloses(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");

            assertThat(repository.findOpenTicket("p1", "1")).map(AutomodTicketRow::ticketId).contains("t1");
            assertThat(repository.findOpenTicket("p1", "2")).isEmpty();
            assertThat(repository.findOpenTicket("p".repeat(200), "1")).isEmpty();
            assertThat(repository.countTicketsOpenedSince(NOW)).isEqualTo(1);
            assertThat(repository.countTicketsOpenedSince(NOW.plusSeconds(1))).isZero();

            database.unitOfWork().write(() -> database.dsl().update(TICKETS).set(TICKETS.STATUS, "closed").where(TICKETS.ID.eq("t1")).execute());

            assertThat(repository.findOpenTicket("p1", "1")).isEmpty();
            assertThat(repository.findTicket("t1")).isPresent();
        }
    }

    @SqlContractTest
    void automodTicketsAreFoundAmongTicketIdsAndFilterTheTicketSearch(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");
            openTicket(database, repository, "t2", "p2", "1");
            database.unitOfWork().write(() -> database.dsl().deleteFrom(AUTOMOD_TICKETS).where(AUTOMOD_TICKETS.TICKET_ID.eq("t2")).execute());

            assertThat(repository.findAutomodTicketIds(List.of("t1", "t2", "t".repeat(500)))).containsExactly("t1");
            assertThat(repository.findAutomodTicketIds(List.of())).isEmpty();

            JooqTicketRepository tickets = new JooqTicketRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(), database.upserts(),
                database.childRows(), database.jsonColumns());
            TicketSearchFilter automodOnly = new TicketSearchFilter(null, null, List.of(), null, List.of(), List.of(), List.of(), true);
            TicketSearchFilter everything = new TicketSearchFilter(null, null, List.of(), null, List.of(), List.of(), List.of(), false);
            assertThat(tickets.search(automodOnly, TicketSortOption.NEWEST, 1, 10).tickets()).extracting(TicketSummary::getId)
                .containsExactly("t1");
            assertThat(tickets.search(automodOnly, TicketSortOption.NEWEST, 1, 10).counts().open()).isEqualTo(1);
            assertThat(tickets.search(everything, TicketSortOption.NEWEST, 1, 10).counts().open()).isEqualTo(2);
        }
    }

    @SqlContractTest
    void episodesAreAdmittedUpToTheCapAndADroppedOneIsCountedAndKeepsTheTicketActive(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");

            assertThat(database.unitOfWork().write(() -> repository.admitEpisode("t1", 2, NOW.plusSeconds(1)))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.admitEpisode("t1", 2, NOW.plusSeconds(2)))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.admitEpisode("t1", 2, NOW.plusSeconds(3)))).isFalse();

            AutomodTicketRow ticket = repository.findTicket("t1").orElseThrow();
            assertThat(ticket.episodeCount()).isEqualTo(2);
            assertThat(ticket.droppedEpisodes()).isEqualTo(1);
            assertThat(ticket.lastEpisodeAt()).isEqualTo(NOW.plusSeconds(3));
        }
    }

    @SqlContractTest
    void anEpisodeRoundTripsAndIsDecidedOnlyOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");
            AutomodEpisodeRow episode = episode("e1", "t1", NOW);
            database.unitOfWork().write(() -> {
                repository.insertEpisode(episode);
                return null;
            });

            assertThat(repository.findEpisode("e1")).contains(episode);
            assertThat(repository.findByTicket("t1")).containsExactly(episode);
            assertThat(repository.hasPending("t1")).isTrue();
            assertThat(repository.hasPending("t2")).isFalse();

            assertThat(database.unitOfWork().write(() -> repository.decide("e1", EpisodeDecision.AGREED, "staff-1", NOW.plusSeconds(5), "P1")))
                .isTrue();
            assertThat(database.unitOfWork().write(() -> repository.decide("e1", EpisodeDecision.DISAGREED, "staff-2", NOW.plusSeconds(6), null)))
                .isFalse();

            assertThat(repository.hasPending("t1")).isFalse();
            AutomodEpisodeRow decided = repository.findEpisode("e1").orElseThrow();
            assertThat(decided.decision()).isEqualTo(EpisodeDecision.AGREED);
            assertThat(decided.decidedBy()).isEqualTo("staff-1");
            assertThat(decided.punishmentId()).isEqualTo("P1");
            assertThat(repository.findByPunishment("P1")).map(AutomodEpisodeRow::id).contains("e1");
        }
    }

    @ExternalDialectTest
    void theLongestEvidenceOfThreeByteCharactersIsStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");
            String longest = "\u6f22".repeat(WindowLine.MAX_EVIDENCE_CODE_POINTS);
            List<EpisodeEvidence> evidence = IntStream.rangeClosed(1, LONGEST_EVIDENCE_LINES)
                .mapToObj(line -> EpisodeEvidence.chat(line, "Steve", longest, NOW, "lobby", true))
                .toList();
            AutomodEpisodeRow episode = new AutomodEpisodeRow("e1", "t1", "p1", "1", EpisodeSource.CHAT, NOW, evidence, null,
                EpisodeDecision.PENDING, null, null, null, "f1");

            database.unitOfWork().write(() -> {
                repository.insertEpisode(episode);
                return null;
            });

            assertThat(repository.findEpisode("e1")).contains(episode);
        }
    }

    @SqlContractTest
    void closingATicketLeavesItsPendingEpisodesForTheSweepThatMarksThemUnreviewed(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository repository = new JooqAutomodEpisodeRepository(database.dsl());
            openTicket(database, repository, "t1", "p1", "1");
            openTicket(database, repository, "t2", "p2", "1");
            database.unitOfWork().write(() -> {
                repository.insertEpisode(episode("e1", "t1", NOW));
                repository.insertEpisode(episode("e2", "t1", NOW.plusSeconds(1)));
                repository.insertEpisode(episode("e3", "t2", NOW));
                return null;
            });
            database.unitOfWork().write(() -> repository.decide("e2", EpisodeDecision.DISAGREED, "staff", NOW, null));
            database.unitOfWork().write(() -> database.dsl().update(TICKETS).set(TICKETS.STATUS, "closed").where(TICKETS.ID.eq("t1")).execute());

            assertThat(repository.findClosedTicketsWithPendingEpisodesWithoutAction(10)).containsExactly("t1");
            assertThat(database.unitOfWork().write(() -> repository.markUnreviewedWithoutAction("t1", NOW.plusSeconds(9)))).isEqualTo(1);
            assertThat(repository.findClosedTicketsWithPendingEpisodesWithoutAction(10)).isEmpty();
            assertThat(repository.findEpisode("e1").orElseThrow().decision()).isEqualTo(EpisodeDecision.UNREVIEWED);
            assertThat(repository.findEpisode("e2").orElseThrow().decision()).isEqualTo(EpisodeDecision.DISAGREED);
            assertThat(repository.findIdleOpenTickets(NOW.plusSeconds(1), 10)).containsExactly("t2");
        }
    }

    @SqlContractTest
    void outcomesAreCountedPerTargetUnderOneFingerprintAndExpireByAge(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqLiveOutcomeRepository repository = new JooqLiveOutcomeRepository(database.dsl(), database.unitOfWork());
            Sequencer sequencer = database.sequencer();
            database.unitOfWork().write(() -> {
                repository.insert(new LiveOutcomeRow(sequencer.next(), "1", null, true, "f1", NOW));
                repository.insert(new LiveOutcomeRow(sequencer.next(), "1", null, false, "f1", NOW));
                repository.insert(new LiveOutcomeRow(sequencer.next(), "2", null, true, "f1", NOW));
                repository.insert(new LiveOutcomeRow(sequencer.next(), "1", null, true, "f2", NOW));
                return null;
            });

            assertThat(repository.countsByTarget("f1", NOW.minusSeconds(1)))
                .containsEntry("1", new OutcomeCounts(2, 1))
                .containsEntry("2", new OutcomeCounts(1, 1))
                .hasSize(2);
            assertThat(repository.countsByTarget("f".repeat(200), NOW)).isEmpty();
            assertThat(repository.deleteOldestBatch(NOW.plus(Duration.ofDays(1)), 500)).isEqualTo(4);
            assertThat(repository.countsByTarget("f1", NOW.minusSeconds(1))).isEmpty();
        }
    }

    @SqlContractTest
    void aWatchIsReplacedForTheSamePlayerAndOnlyActiveWatchesCount(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqLiveWatchRepository repository = new JooqLiveWatchRepository(database.dsl(), database.upserts());
            database.unitOfWork().write(() -> {
                repository.put(new LiveWatchRow("p1", "u1", "first", "staff", NOW, NOW.plusSeconds(60)));
                repository.put(new LiveWatchRow("p1", "u1", "second", "staff", NOW, NOW.plusSeconds(120)));
                repository.put(new LiveWatchRow("p2", "u2", "old", "staff", NOW, NOW.plusSeconds(10)));
                return null;
            });

            assertThat(repository.exists("p1", NOW.plusSeconds(90))).isTrue();
            assertThat(repository.exists("p2", NOW.plusSeconds(90))).isFalse();
            assertThat(repository.countActive(NOW.plusSeconds(5))).isEqualTo(2);
            assertThat(repository.findActive(NOW.plusSeconds(5), 10)).extracting(LiveWatchRow::reason).containsExactly("old", "second");
            assertThat(database.unitOfWork().write(() -> repository.remove("p1"))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.remove("p1"))).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.remove("p".repeat(200)))).isFalse();
        }
    }

    @SqlContractTest
    void watchAddsAreCountedPerStaffSinceAGivenTime(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqLiveWatchRepository repository = new JooqLiveWatchRepository(database.dsl(), database.upserts());
            database.unitOfWork().write(() -> {
                repository.recordAdd("staff-1", NOW, NOW.plus(Duration.ofDays(1)));
                repository.recordAdd("staff-1", NOW.plusSeconds(10), NOW.plus(Duration.ofDays(1)));
                repository.recordAdd("staff-2", NOW.plusSeconds(10), NOW.plus(Duration.ofDays(1)));
                return null;
            });

            assertThat(repository.countAddsSince("staff-1", NOW)).isEqualTo(2);
            assertThat(repository.countAddsSince("staff-1", NOW.plusSeconds(5))).isEqualTo(1);
            assertThat(repository.countAddsSince("staff-2", NOW)).isEqualTo(1);
            assertThat(repository.countAddsSince("s".repeat(500), NOW)).isZero();
        }
    }

    @SqlContractTest
    void anOverlongWatchReasonIsRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqLiveWatchRepository repository = new JooqLiveWatchRepository(database.dsl(), database.upserts());

            assertThatThrownBy(() -> database.unitOfWork().write(() -> {
                repository.put(new LiveWatchRow("p1", "u1", "r".repeat(201), "staff", NOW, NOW.plusSeconds(60)));
                return null;
            })).isInstanceOf(ValueTooLongException.class);
        }
    }

    @SqlContractTest
    void anOverlongWatchActorIsRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqLiveWatchRepository repository = new JooqLiveWatchRepository(database.dsl(), database.upserts());

            assertThatThrownBy(() -> database.unitOfWork().write(() -> {
                repository.put(new LiveWatchRow("p1", "u1", "reason", "s".repeat(500), NOW, NOW.plusSeconds(60)));
                return null;
            })).isInstanceOf(ValueTooLongException.class);
        }
    }

    private static void openTicket(SqlTestDatabase database, JooqAutomodEpisodeRepository repository, String ticketId, String playerId,
                                   String outcomeTarget) {
        database.unitOfWork().write(() -> {
            database.dsl().insertInto(TICKETS)
                .set(TICKETS.ID, ticketId)
                .set(TICKETS.TYPE, "chat")
                .set(TICKETS.STATUS, "open")
                .set(TICKETS.PRIORITY, "normal")
                .set(TICKETS.PUBLIC_ACCESS_KEY, "key-" + ticketId)
                .set(TICKETS.CREATED_AT, NOW)
                .set(TICKETS.UPDATED_AT, NOW)
                .execute();
            repository.insertTicket(new AutomodTicketRow(ticketId, playerId, outcomeTarget, NOW, NOW, 0, 0));
            return null;
        });
    }

    private static AutomodEpisodeRow episode(String id, String ticketId, Instant openedAt) {
        return new AutomodEpisodeRow(id, ticketId, "p1", "1", EpisodeSource.CHAT, openedAt,
            List.of(EpisodeEvidence.chat(7, "Steve", "line", openedAt, "lobby", true)), null, EpisodeDecision.PENDING, null, null, null, "f1");
    }
}
