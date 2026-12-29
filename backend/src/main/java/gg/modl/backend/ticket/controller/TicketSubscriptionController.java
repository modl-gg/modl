package gg.modl.backend.ticket.controller;

import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.dto.response.SubscriptionUpdateResponse;
import gg.modl.backend.ticket.assignment.TicketSubscriptionService;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.proto.modl.v1.MarkTicketSubscriptionReadResponse;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.SubscriptionUpdatesResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_TICKET_SUBSCRIPTIONS)
@RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.TICKET_REPLY_ALL)
@RequiredArgsConstructor
@Validated
public class TicketSubscriptionController {
    private final TicketSubscriptionService subscriptionService;
    private final RealtimeEventPublisher realtimeEventPublisher;

    @PostMapping("/tickets/{ticketId}/read")
    public ResponseEntity<MarkTicketSubscriptionReadResponse> markTicketAsRead(
        @PathVariable String ticketId,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        subscriptionService.markTicketAsRead(server, ticketId, staffEmail);
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_NOTIFICATIONS, ticketId);
        return ResponseEntity.ok(PanelTicketProtoMapper.toMarkTicketReadResponse("All updates for ticket marked as read"));
    }

    @GetMapping("/assigned-updates")
    public ResponseEntity<SubscriptionUpdatesResponse> getAssignedUpdates(
        @RequestParam(defaultValue = "10") @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN) @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX) int limit,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        List<SubscriptionUpdateResponse> updates = subscriptionService.getAssignedTicketUpdates(server, staffEmail, limit);
        return ResponseEntity.ok(PanelTicketProtoMapper.toSubscriptionUpdatesResponse(updates));
    }
}
