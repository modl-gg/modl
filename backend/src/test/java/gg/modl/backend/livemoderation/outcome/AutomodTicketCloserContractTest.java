package gg.modl.backend.livemoderation.outcome;

import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.decision.AiSuggestionDecided;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.AutomodTicketRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.repository.JooqAutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.JooqLiveOutcomeRepository;
import gg.modl.backend.livemoderation.repository.OutcomeCounts;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.ClosedTicket;
import gg.modl.backend.ticket.service.ReportCloser;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class AutomodTicketCloserContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final PunishmentIssuer ALICE = PunishmentIssuer.staff("Alice", "staff-alice");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void anAutomatedMuteOnAClosedTicketWaitsForItsJudgementThroughTheSweep(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = new JooqAutomodEpisodeRepository(database.dsl());
            JooqLiveOutcomeRepository outcomes = new JooqLiveOutcomeRepository(database.dsl(), database.unitOfWork());
            IssuerNameResolver issuerNames = mock(IssuerNameResolver.class);
            when(issuerNames.resolve(eq("staff-alice"), isNull(), any())).thenReturn("Alice");
            AgreementRecorder agreements = agreements(database, episodes, outcomes, issuerNames);
            AutomodClosureDecider decider = new AutomodClosureDecider(episodes, agreements, mock(AiDecisions.class), database.clock());
            AutomodTicketCloser closer = new AutomodTicketCloser(episodes, mock(ReportCloser.class), mock(InstanceContext.class),
                mock(ScheduledDatabaseJobs.class), database.unitOfWork(), database.clock());
            insertTicket(database, episodes);

            database.unitOfWork().write(() -> {
                database.dsl().update(TICKETS).set(TICKETS.STATUS, "closed").where(TICKETS.ID.eq("CHAT-1")).execute();
                decider.closedWithoutAction(new ClosedTicket("CHAT-1", TicketCategory.CHAT, AutomodTickets.CREATOR), ALICE);
                return null;
            });
            database.clock().advance(Duration.ofHours(1));
            closer.closeIdleAndSettleClosed();

            assertThat(episodes.findEpisode("E-MUTED").orElseThrow().decision()).isEqualTo(EpisodeDecision.PENDING);
            assertThat(episodes.findEpisode("E-PLAIN").orElseThrow().decision()).isEqualTo(EpisodeDecision.DISAGREED);

            agreements.suggestionDecided(new AiSuggestionDecided(null, "P-1", AiDecision.PARDONED, "staff-alice", null,
                database.clock().instant()));

            AutomodEpisodeRow decided = episodes.findEpisode("E-MUTED").orElseThrow();
            assertThat(decided.decision()).isEqualTo(EpisodeDecision.DISAGREED);
            assertThat(decided.decidedBy()).isEqualTo("Alice");
            assertThat(outcomes.countsByTarget("f1", NOW.minusSeconds(1))).containsEntry("4", new OutcomeCounts(2, 0));
        }
    }

    @SqlContractTest
    void aRolledBackCloseLeavesItsEpisodesUndecided(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = new JooqAutomodEpisodeRepository(database.dsl());
            JooqLiveOutcomeRepository outcomes = new JooqLiveOutcomeRepository(database.dsl(), database.unitOfWork());
            List<Object> published = new ArrayList<>();
            AutomodClosureDecider decider = new AutomodClosureDecider(episodes,
                agreements(database, episodes, outcomes, mock(IssuerNameResolver.class)),
                new AiDecisions(database.unitOfWork(), published::add, database.clock()), database.clock());
            insertTicket(database, episodes);
            ClosedTicket closed = new ClosedTicket("CHAT-1", TicketCategory.CHAT, AutomodTickets.CREATOR);
            Runnable failingClose = () -> {
                decider.closedWithoutAction(closed, ALICE);
                throw new IllegalStateException("the close failed");
            };

            assertThatThrownBy(() -> database.unitOfWork().write(failingClose)).isInstanceOf(IllegalStateException.class);
            assertThat(episodes.findEpisode("E-PLAIN").orElseThrow().decision()).isEqualTo(EpisodeDecision.PENDING);
            assertThat(outcomes.countsByTarget("f1", NOW.minusSeconds(1))).isEmpty();
            assertThat(published).isEmpty();

            database.unitOfWork().write(() -> decider.closedWithoutAction(closed, ALICE));
            assertThat(episodes.findEpisode("E-PLAIN").orElseThrow().decision()).isEqualTo(EpisodeDecision.DISAGREED);
            assertThat(published).hasSize(1);
        }
    }

    @SqlContractTest
    void theIdleCloseLeavesAnAutomatedMuteForItsJudgement(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqAutomodEpisodeRepository episodes = new JooqAutomodEpisodeRepository(database.dsl());
            AutomodTicketCloser closer = new AutomodTicketCloser(episodes, mock(ReportCloser.class), mock(InstanceContext.class),
                mock(ScheduledDatabaseJobs.class), database.unitOfWork(), database.clock());
            insertTicket(database, episodes);
            database.clock().advance(AutomodTicketCloser.IDLE.plusHours(1));

            closer.closeIdleAndSettleClosed();

            assertThat(episodes.findEpisode("E-MUTED").orElseThrow().decision()).isEqualTo(EpisodeDecision.PENDING);
            assertThat(episodes.findEpisode("E-PLAIN").orElseThrow().decision()).isEqualTo(EpisodeDecision.UNREVIEWED);
        }
    }

    private static AgreementRecorder agreements(SqlTestDatabase database, JooqAutomodEpisodeRepository episodes,
                                                JooqLiveOutcomeRepository outcomes, IssuerNameResolver issuerNames) {
        return new AgreementRecorder(episodes, outcomes, mock(DemotionWatcher.class), issuerNames, mock(InstanceContext.class),
            database.unitOfWork(), database.sequencer());
    }

    private static void insertTicket(SqlTestDatabase database, JooqAutomodEpisodeRepository episodes) {
        database.unitOfWork().write(() -> {
            database.dsl().insertInto(TICKETS)
                .set(TICKETS.ID, "CHAT-1")
                .set(TICKETS.TYPE, "chat")
                .set(TICKETS.STATUS, "open")
                .set(TICKETS.PRIORITY, "normal")
                .set(TICKETS.PUBLIC_ACCESS_KEY, "key-CHAT-1")
                .set(TICKETS.CREATED_AT, NOW)
                .set(TICKETS.UPDATED_AT, NOW)
                .execute();
            episodes.insertTicket(new AutomodTicketRow("CHAT-1", "p1", "4", NOW, NOW, 2, 0));
            episodes.insertEpisode(episode("E-MUTED", "P-1"));
            episodes.insertEpisode(episode("E-PLAIN", null));
            return null;
        });
    }

    private static AutomodEpisodeRow episode(String id, String punishmentId) {
        return new AutomodEpisodeRow(id, "CHAT-1", "p1", "4", EpisodeSource.CHAT, NOW,
            List.of(EpisodeEvidence.chat(7, "Steve", "line", NOW, "lobby", true)), null, EpisodeDecision.PENDING, null, null, punishmentId, "f1");
    }
}
