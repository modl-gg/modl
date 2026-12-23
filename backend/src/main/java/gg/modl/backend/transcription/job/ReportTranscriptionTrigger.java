package gg.modl.backend.transcription.job;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.authorization.PanelPrincipalPermissions;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.ReportTranscriptionMode;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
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
    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;
    private final UnitOfWork unitOfWork;

    public void reportChanged(Server server, Ticket ticket) {
        if (transcribable(ticket) && mode(server) == ReportTranscriptionMode.AUTO) {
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
        if (!transcribable(ticket)) {
            return;
        }
        ReportTranscriptionMode mode = mode(server);
        List<String> clipIds = media.stream()
            .filter(view -> view.kind() == MediaKind.VOICE)
            .map(TicketMediaView::id)
            .distinct()
            .toList();
        if (mode == ReportTranscriptionMode.OFF || clipIds.isEmpty() || !mayListen(server, staffEmail)) {
            return;
        }
        List<String> awaiting = jobs.awaitingTranscription(clipIds);
        if (!awaiting.isEmpty()) {
            deferred.request(awaiting, mode == ReportTranscriptionMode.AUTO ? TranscriptionRequester.REPORT : TranscriptionRequester.ON_OPEN,
                ticket.getCreatorUuid());
        }
    }

    private static boolean transcribable(Ticket ticket) {
        return ticket.getType() != null && ticket.getType().isReport() && !ticket.isClosed();
    }

    private ReportTranscriptionMode mode(Server server) {
        return moderationSettings.getAIModerationSettings(server).getReportTranscription();
    }

    private boolean mayListen(Server server, @Nullable String staffEmail) {
        RoleAuthorization.PerformerAuthority performer = roleAuthorization.panelPerformer(server, staffEmail);
        if (!performer.identified()) {
            return false;
        }
        PanelPrincipalPermissions permissions =
            new PanelPrincipalPermissions(server, performer.roleId(), performer.superAdmin(), permissionService);
        return permissions.canViewPlayers() && permissions.has(PermissionService.VOICE_LISTEN);
    }
}
