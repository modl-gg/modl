package gg.modl.backend.transcription.job;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.service.AutomodTicketIndex;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportTranscriptionTrigger {
    private final AIModerationSettingsService moderationSettings;
    private final TicketMediaRepository ticketMedia;
    private final TranscriptionJobs jobs;
    private final DeferredReportTranscription deferred;
    private final AutomodTicketIndex automodTickets;
    private final UnitOfWork unitOfWork;

    public void reportChanged(Server server, Ticket ticket) {
        if (transcribable(ticket) && moderationSettings.getAIModerationSettings(server).getReportTranscription() == ReportTranscriptionMode.AUTO
            && !automod(ticket)) {
            List<String> clipIds = unitOfWork.read(() -> ticketMedia.listByTicket(ticket.getId())).stream()
                .filter(media -> media.kind() == MediaKind.VOICE)
                .map(TicketMedia::mediaId)
                .distinct()
                .toList();
            if (!clipIds.isEmpty()) {
                jobs.requestAutomatic(clipIds, TranscriptionRequester.REPORT, ticket.getCreatorUuid());
            }
        }
    }

    public void reportOpened(Server server, @Nullable String staffEmail, Ticket ticket, List<TicketMediaView> media) {
        List<String> clipIds = media.stream()
            .filter(view -> view.kind() == MediaKind.VOICE && view.status() == MediaStatus.COMPLETE)
            .map(TicketMediaView::id)
            .distinct()
            .toList();
        if (!transcribable(ticket) || clipIds.isEmpty()) {
            return;
        }
        ReportTranscriptionMode mode = moderationSettings.getAIModerationSettings(server).getReportTranscription();
        if (mode != ReportTranscriptionMode.OFF && !automod(ticket)) {
            deferred.opened(server, staffEmail, ticket.getCreatorUuid(), clipIds, mode);
        }
    }

    private boolean automod(Ticket ticket) {
        return unitOfWork.read(() -> !automodTickets.automodAmong(List.of(ticket)).isEmpty());
    }

    private static boolean transcribable(Ticket ticket) {
        return ticket.getType() != null && ticket.getType().isReport() && !ticket.isClosed();
    }
}
