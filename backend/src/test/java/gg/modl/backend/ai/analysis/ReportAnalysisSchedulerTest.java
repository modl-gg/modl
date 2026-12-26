package gg.modl.backend.ai.analysis;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.JooqTicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.TicketMediaDetached;
import gg.modl.backend.voice.service.VoiceClipSettled;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportAnalysisSchedulerTest {
    private static final Server SERVER = TestServers.server("server", "owner@example.com");
    private static final Duration PAST_THE_WAIT = AnalysisRound.VOICE_WAIT.plusMinutes(1);

    private final AITicketAnalysisService analysis = mock(AITicketAnalysisService.class);
    private final ReportAnalysisAttempts attempts = new ReportAnalysisAttempts();
    private final InstanceContext instance = mock(InstanceContext.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void everyOpenReportWithoutAnAnalysisPastTheWaitIsTriedAgain(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            fixture.report("CHAT-100001", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, true);
            fixture.report("CHAT-100002", TicketCategory.CHAT, TicketStatus.CLOSED, null, NOW, true);
            fixture.report("CHAT-100003", TicketCategory.CHAT, TicketStatus.OPEN, analysed(), NOW, true);
            fixture.report("CHAT-100005", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, false);
            fixture.report("CHAT-100006", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW.plus(Duration.ofMinutes(5)), true);
            ReportAnalysisScheduler scheduler = fixture.scheduler();

            harness.database().clock().advance(PAST_THE_WAIT);
            scheduler.sweep();

            verify(analysis).retryAsync(SERVER, "CHAT-100001");
            verify(analysis).retryAsync(SERVER, "CHAT-100005");
            verify(analysis, times(2)).retryAsync(any(), anyString());
        }
    }

    @SqlContractTest
    void aReportIsTriedUntilItIsSettledOrFailedThreeTimesOrIsTooOld(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            for (String report : List.of("CHAT-100001", "CHAT-100002", "CHAT-100003")) {
                fixture.report(report, TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, false);
            }
            ReportAnalysisScheduler scheduler = fixture.scheduler();
            harness.database().clock().advance(PAST_THE_WAIT);
            attempts.record("CHAT-100001", AnalysisAttempt.SETTLED);

            for (int pass = 0; pass < ReportAnalysisAttempts.MAX_FAILURES + 1; pass++) {
                scheduler.sweep();
                attempts.record("CHAT-100002", AnalysisAttempt.FAILED);
                attempts.record("CHAT-100003", AnalysisAttempt.DEFERRED);
            }

            verify(analysis, never()).retryAsync(SERVER, "CHAT-100001");
            verify(analysis, times(ReportAnalysisAttempts.MAX_FAILURES)).retryAsync(SERVER, "CHAT-100002");
            verify(analysis, times(ReportAnalysisAttempts.MAX_FAILURES + 1)).retryAsync(SERVER, "CHAT-100003");

            clearInvocations(analysis);
            harness.database().clock().advance(ReportAnalysisScheduler.SWEEP_WINDOW);
            scheduler.sweep();

            verify(analysis, never()).retryAsync(any(), anyString());
        }
    }

    @SqlContractTest
    void aPassSkipsWholePagesOfSettledReportsAndStartsOnlyAFew(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            int settled = ReportAnalysisScheduler.SWEEP_PAGE + 1;
            IntStream.range(0, settled + ReportAnalysisScheduler.MAX_RETRIES_PER_SWEEP + 1).forEach(index -> {
                String report = "CHAT-" + (200_000 + index);
                fixture.report(report, TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, false);
                if (index < settled) {
                    attempts.record(report, AnalysisAttempt.SETTLED);
                }
            });

            harness.database().clock().advance(PAST_THE_WAIT);
            fixture.scheduler().sweep();

            verify(analysis, times(ReportAnalysisScheduler.MAX_RETRIES_PER_SWEEP)).retryAsync(any(), anyString());
        }
    }

    @SqlContractTest
    void nothingStartsWhileAnalysisAcceptsNoWork(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            fixture.report("CHAT-100001", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, false);
            when(analysis.acceptsWork(SERVER)).thenReturn(false);

            harness.database().clock().advance(PAST_THE_WAIT);
            fixture.scheduler().sweep();

            verify(analysis, never()).retryAsync(any(), anyString());
        }
    }

    @Test
    void aVoiceClipThatSettlesOrIsDeletedFollowsUpItsReports() {
        ReportFollowUp followUp = mock(ReportFollowUp.class);
        ReportAnalysisScheduler scheduler = new ReportAnalysisScheduler(analysis, followUp, instance, mock(TicketRepository.class), attempts,
            mock(ScheduledDatabaseJobs.class), new ImmediateUnitOfWork(), Clock.systemUTC());

        scheduler.clipSettled(new VoiceClipSettled("clip"));
        scheduler.mediaDetached(new TicketMediaDetached(MediaKind.REPLAY, Set.of("replay-report")));
        scheduler.mediaDetached(new TicketMediaDetached(MediaKind.VOICE, Set.of("voice-report")));

        verify(followUp).clipSettled("clip");
        verify(followUp).clipsDetached(Set.of("voice-report"));
        verifyNoMoreInteractions(followUp);
    }

    private static AIAnalysisResult analysed() {
        return AIAnalysisResult.builder().analysis("none").createdAt(NOW).build();
    }

    private final class Fixture {
        private final TicketHarness harness;
        private final JooqTicketMediaRepository media;

        private Fixture(TicketHarness harness) {
            this.harness = harness;
            this.media = new JooqTicketMediaRepository(harness.database().dsl(), harness.database().insertIfAbsent());
            when(instance.instance()).thenReturn(SERVER);
            when(analysis.acceptsWork(SERVER)).thenReturn(true);
        }

        private void report(String id, TicketCategory category, TicketStatus status, AIAnalysisResult existing, Instant created,
                            boolean withVoice) {
            harness.insert(TicketHarness.ticket(id)
                .type(category)
                .status(status)
                .reportedPlayer("Player")
                .aiAnalysis(existing)
                .created(created)
                .chatMessages(List.of(new Ticket.ChatMessage("bad chat", created, "Player"))));
            if (withVoice) {
                harness.database().unitOfWork().write(() -> media.attach(new TicketMedia(id, MediaKind.VOICE, "clip-" + id, created)));
            }
        }

        private ReportAnalysisScheduler scheduler() {
            return new ReportAnalysisScheduler(analysis, mock(ReportFollowUp.class), instance, harness.tickets(), attempts, mock(ScheduledDatabaseJobs.class),
                harness.database().unitOfWork(), harness.database().clock());
        }
    }
}
