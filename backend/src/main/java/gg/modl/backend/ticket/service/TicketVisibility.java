package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.authorization.PanelPrincipalPermissions;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketVisibility {
    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;

    public TicketResponse visibleTo(Server server, @Nullable String staffEmail, TicketResponse ticket) {
        Optional<PanelPrincipalPermissions> permissions = permissionsOf(server, staffEmail);
        TicketResponse noted = has(permissions, PermissionService.TICKET_VIEW_ALL_NOTES) ? ticket : ticket.withoutNotes();
        return has(permissions, PermissionService.VOICE_LISTEN) ? noted : noted.withMedia(withoutVoiceDetails(ticket.media()));
    }

    public Map<String, List<TicketMediaView>> mediaVisibleTo(Server server, @Nullable String staffEmail,
                                                             Map<String, List<TicketMediaView>> byTicket) {
        if (has(permissionsOf(server, staffEmail), PermissionService.VOICE_LISTEN)) {
            return byTicket;
        }
        Map<String, List<TicketMediaView>> visible = new LinkedHashMap<>();
        byTicket.forEach((ticketId, media) -> visible.put(ticketId, withoutVoiceDetails(media)));
        return visible;
    }

    private static List<TicketMediaView> withoutVoiceDetails(List<TicketMediaView> media) {
        return media.stream().map(TicketMediaView::withoutVoiceDetails).toList();
    }

    private static boolean has(Optional<PanelPrincipalPermissions> permissions, String permission) {
        return permissions.filter(granted -> granted.has(permission)).isPresent();
    }

    private Optional<PanelPrincipalPermissions> permissionsOf(Server server, @Nullable String staffEmail) {
        return PanelPrincipalPermissions.identified(
            server, roleAuthorization.panelPerformer(server, staffEmail), permissionService);
    }
}
