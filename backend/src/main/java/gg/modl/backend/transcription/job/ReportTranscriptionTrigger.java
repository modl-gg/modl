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
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportTranscriptionTrigger {
    private final AIModerationSettingsService moderationSettings;
    private final TicketRepository tickets;
    private final TicketMediaRepository ticketMedia;
    private final TranscriptionJobs jobs;
    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;
    private final UnitOfWork unitOfWork;

    public void reportChanged(Server server, Ticket ticket) {
        if (mode(server) == ReportTranscriptionMode.AUTO) {
            request(ticket, voiceClipsOf(ticket.getId()), TranscriptionRequester.REPORT);
        }
    }

    public void reportOpened(Server server, @Nullable String staffEmail, String ticketId) {
        ReportTranscriptionMode mode = mode(server);
        if (mode == ReportTranscriptionMode.OFF || !mayListen(server, staffEmail)) {
            return;
        }
        List<String> clipIds = voiceClipsOf(ticketId);
        if (clipIds.isEmpty()) {
            return;
        }
        unitOfWork.read(() -> tickets.findById(ticketId))
            .filter(ticket -> ticket.getType() != null && ticket.getType().isReport())
            .ifPresent(ticket -> request(ticket, clipIds,
                mode == ReportTranscriptionMode.AUTO ? TranscriptionRequester.REPORT : TranscriptionRequester.ON_OPEN));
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

    private List<String> voiceClipsOf(String ticketId) {
        return unitOfWork.read(() -> ticketMedia.listByTicket(ticketId)).stream()
            .filter(media -> media.kind() == MediaKind.VOICE)
            .map(TicketMedia::mediaId)
            .distinct()
            .toList();
    }

    private void request(Ticket ticket, List<String> clipIds, TranscriptionRequester requester) {
        if (!ticket.isClosed() && !clipIds.isEmpty()) {
            jobs.requestAutomatic(clipIds, requester, ticket.getCreatorUuid());
        }
    }
}
