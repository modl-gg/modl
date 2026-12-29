package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.media.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.transcription.job.ReportTranscriptionTrigger;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportFollowUp {
    private final AITicketAnalysisService analysis;
    private final ReportTranscriptionTrigger transcription;
    private final InstanceContext instanceContext;
    private final TicketRepository tickets;
    private final TicketMediaRepository ticketMedia;
    private final ScheduledDatabaseJobs scheduled;
    private final UnitOfWork unitOfWork;

    @Async
    public void reportChanged(String ticketId) {
        changed(instanceContext.instance(), ticketId);
    }

    @Async
    public void clipSettled(String clipId) {
        Server server = instanceContext.instance();
        ticketsOf(clipId).forEach(ticketId -> changed(server, ticketId));
    }

    @Async
    public void clipsDetached(Set<String> ticketIds) {
        Server server = instanceContext.instance();
        ticketIds.forEach(ticketId -> analysis.analyzeTicketAsync(server, ticketId));
    }

    @Async
    public void clipTranscribed(String clipId) {
        Server server = instanceContext.instance();
        ticketsOf(clipId).forEach(ticketId -> analysis.analyzeTicketAsync(server, ticketId));
    }

    private void changed(Server server, String ticketId) {
        try {
            scheduled.run("report transcription request", () -> {
                Optional<Ticket> ticket = unitOfWork.read(() -> tickets.findById(ticketId));
                ticket.ifPresent(found -> transcription.reportChanged(server, found));
            });
        } finally {
            analysis.analyzeTicketAsync(server, ticketId);
        }
    }

    private Set<String> ticketsOf(String clipId) {
        return new TreeSet<>(unitOfWork.read(() -> ticketMedia.ticketIdsByMediaId(MediaKind.VOICE, List.of(clipId)))
            .getOrDefault(clipId, Set.of()));
    }
}
