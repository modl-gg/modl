package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.transcription.job.ReportTranscriptionTrigger;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReportFollowUpTest {
    private static final Server SERVER = TestServers.server("server", "owner@example.com");

    private final AITicketAnalysisService analysis = mock(AITicketAnalysisService.class);
    private final InstanceContext instance = mock(InstanceContext.class);
    private final TicketMediaRepository ticketMedia = mock(TicketMediaRepository.class);
    private final ScheduledDatabaseJobs scheduled = mock(ScheduledDatabaseJobs.class);
    private final ReportFollowUp followUp = new ReportFollowUp(analysis, mock(ReportTranscriptionTrigger.class), instance,
        mock(TicketRepository.class), ticketMedia, scheduled, new ImmediateUnitOfWork());

    @BeforeEach
    void instance() {
        when(instance.instance()).thenReturn(SERVER);
    }

    @Test
    void aFailingTranscriptionRequestNeverSkipsTheAnalysis() {
        when(scheduled.run(anyString(), any())).thenThrow(new IllegalStateException("database busy"));

        assertThatThrownBy(() -> followUp.reportChanged("ticket")).isInstanceOf(IllegalStateException.class);

        verify(analysis).analyzeTicketAsync(SERVER, "ticket");
    }

    @Test
    void aSettledClipFollowsUpEveryReportItIsAttachedTo() {
        when(ticketMedia.ticketIdsByMediaId(MediaKind.VOICE, List.of("clip"))).thenReturn(Map.of("clip", Set.of("b", "a")));

        followUp.clipSettled("clip");

        verify(analysis).analyzeTicketAsync(SERVER, "a");
        verify(analysis).analyzeTicketAsync(SERVER, "b");
    }

    @Test
    void everyReportThatLostAClipIsAnalysedAgain() {
        followUp.clipsDetached(Set.of("a", "b"));

        verify(analysis).analyzeTicketAsync(SERVER, "a");
        verify(analysis).analyzeTicketAsync(SERVER, "b");
    }
}
