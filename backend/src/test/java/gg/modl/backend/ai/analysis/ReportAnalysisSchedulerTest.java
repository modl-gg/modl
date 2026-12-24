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
import gg.modl.backend.ticket.repository.TicketMediaRepository;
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
    private final InstanceContext instance = mock(InstanceContext.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void onlyOpenChatReportsWithVoiceAndNoAnalysisPastTheWaitAreAnalysedEachOnce(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            fixture.report("CHAT-100001", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, true);
            fixture.report("CHAT-100002", TicketCategory.CHAT, TicketStatus.CLOSED, null, NOW, true);
            fixture.report("CHAT-100003", TicketCategory.CHAT, TicketStatus.OPEN, analysed(), NOW, true);
            fixture.report("PLAYER-100004", TicketCategory.PLAYER, TicketStatus.OPEN, null, NOW, true);
            fixture.report("CHAT-100005", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW, false);
            fixture.report("CHAT-100006", TicketCategory.CHAT, TicketStatus.OPEN, null, NOW.plus(Duration.ofMinutes(5)), true);
            ReportAnalysisScheduler scheduler = fixture.scheduler();

            harness.database().clock().advance(PAST_THE_WAIT);
            scheduler.sweep();

            verify(analysis).analyzeTicketAsync(SERVER, "CHAT-100001");
            verify(analysis, times(1)).analyzeTicketAsync(any(), anyString());

            clearInvocations(analysis);
            harness.database().clock().advance(Duration.ofMinutes(5));
            scheduler.sweep();

            verify(analysis).analyzeTicketAsync(SERVER, "CHAT-100006");
            verify(analysis, never()).analyzeTicketAsync(SERVER, "CHAT-100001");
            verify(analysis, times(1)).analyzeTicketAsync(any(), anyString());
        }
    }

    @SqlContractTest
    void aPassPagesThroughMoreReportsThanOnePage(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory.resolve(UUID.randomUUID().toString()))) {
            Fixture fixture = new Fixture(harness);
            int reports = ReportAnalysisScheduler.SWEEP_PAGE + 1;
            IntStream.range(0, reports).forEach(index -> fixture.report("CHAT-" + (200_000 + index), TicketCategory.CHAT, TicketStatus.OPEN,
                null, NOW, true));

            harness.database().clock().advance(PAST_THE_WAIT);
            fixture.scheduler().sweep();

            verify(analysis, times(reports)).analyzeTicketAsync(any(), anyString());
        }
    }

    @Test
    void aVoiceClipThatSettlesOrIsDeletedFollowsUpItsReports() {
        ReportFollowUp followUp = mock(ReportFollowUp.class);
        ReportAnalysisScheduler scheduler = new ReportAnalysisScheduler(analysis, followUp, instance, mock(TicketMediaRepository.class),
            mock(ScheduledDatabaseJobs.class), new ImmediateUnitOfWork(), Clock.systemUTC());

        scheduler.clipSettled(new VoiceClipSettled("clip"));
        scheduler.mediaDetached(new TicketMediaDetached(MediaKind.REPLAY, Set.of("replay-report")));
        scheduler.mediaDetached(new TicketMediaDetached(MediaKind.VOICE, Set.of("voice-report")));

        verify(followUp).clipSettled("clip");
        verify(followUp).clipsDetached(Set.of("voice-report"));
        verifyNoMoreInteractions(followUp);
    }

    private static AIAnalysisResult analysed() {
        return AIAnalysisResult.builder().analysis("none").createdAt(NOW).rawResponse("{}").build();
    }

    private final class Fixture {
        private final TicketHarness harness;
        private final JooqTicketMediaRepository media;

        private Fixture(TicketHarness harness) {
            this.harness = harness;
            this.media = new JooqTicketMediaRepository(harness.database().dsl(), harness.database().insertIfAbsent());
            when(instance.instance()).thenReturn(SERVER);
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
            return new ReportAnalysisScheduler(analysis, mock(ReportFollowUp.class), instance, media, mock(ScheduledDatabaseJobs.class),
                harness.database().unitOfWork(), harness.database().clock());
        }
    }
}
