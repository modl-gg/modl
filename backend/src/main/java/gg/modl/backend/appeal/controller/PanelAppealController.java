package gg.modl.backend.appeal.controller;

import gg.modl.backend.appeal.service.AppealService;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.service.TicketNoteVisibility;
import gg.modl.proto.modl.v1.AppealTicketsResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_APPEALS)
@RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.APPEAL_MODIFY)
@RequiredArgsConstructor
public class PanelAppealController {
    private final AppealService appealService;
    private final TicketNoteVisibility noteVisibility;

    @GetMapping("/punishment/{punishmentId}")
    public ResponseEntity<AppealTicketsResponse> getAppealsByPunishment(
        @PathVariable String punishmentId,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        List<TicketResponse> appeals = noteVisibility.visibleTo(server, RequestUtil.getSessionEmail(request),
            appealService.getAppealsByPunishment(server, punishmentId));

        if (appeals.isEmpty()) {
            throw new ResourceNotFoundException("No appeals for this punishment");
        }

        return ResponseEntity.ok(PanelAppealProtoMapper.toAppealTicketsResponse(appeals));
    }
}
