package gg.modl.backend.ticket.controller;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.dto.response.PaginatedTicketsResponse;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.assignment.TicketAssignmentService;
import gg.modl.backend.ticket.media.TicketMediaQuery;
import gg.modl.backend.ticket.service.TicketNoteRateLimit;
import gg.modl.backend.ticket.service.TicketReplyService;
import gg.modl.backend.ticket.service.TicketSearchService;
import gg.modl.backend.ticket.service.TicketService;
import gg.modl.backend.ticket.assignment.TicketSubscriptionService;
import gg.modl.backend.ticket.service.TicketVisibility;
import gg.modl.backend.transcription.job.ReportTranscriptionTrigger;
import gg.modl.proto.modl.v1.AISuggestionActionResponse;
import gg.modl.proto.modl.v1.AssignableStaffResponse;
import gg.modl.proto.modl.v1.TicketAssignees;
import gg.modl.proto.modl.v1.TicketsMediaResponse;
import gg.modl.proto.modl.v1.AddNoteRequest;
import gg.modl.proto.modl.v1.AddReplyRequest;
import gg.modl.proto.modl.v1.AddTagRequest;
import gg.modl.proto.modl.v1.AddTicketReplyResponse;
import gg.modl.proto.modl.v1.BulkTicketUpdateResponse;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PlayerTicketsResponse;
import gg.modl.proto.modl.v1.TicketNote;
import gg.modl.proto.modl.v1.TicketTagsResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_TICKETS)
@RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.TICKET_REPLY_ALL)
@RequiredArgsConstructor
@Validated
public class PanelTicketController {
    private final TicketService ticketService;
    private final TicketSearchService ticketSearchService;
    private final TicketReplyService ticketReplyService;
    private final TicketAssignmentService assignmentService;
    private final TicketSubscriptionService subscriptionService;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final IssuerNameResolver issuerNameResolver;
    private final TicketVisibility visibility;
    private final TicketNoteRateLimit noteRateLimit;
    private final ClientIpResolver clientIpResolver;
    private final AITicketAnalysisService aiTicketAnalysisService;
    private final ReportTranscriptionTrigger reportTranscription;
    private final TicketMediaQuery ticketMedia;

    @GetMapping
    public ResponseEntity<gg.modl.proto.modl.v1.PaginatedTicketsResponse> searchTickets(
        @RequestParam(defaultValue = "1") @Min(RequestValidationLimits.PAGINATION_PAGE_MIN) int page,
        @RequestParam(defaultValue = "10") @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN) @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX) int limit,
        @RequestParam(required = false) @Nullable String search,
        @RequestParam(required = false) @Nullable String status,
        @RequestParam(required = false) @Nullable List<String> type,
        @RequestParam(required = false) @Nullable String author,
        @RequestParam(required = false) @Nullable List<String> labels,
        @RequestParam(required = false) @Nullable List<String> assignee,
        @RequestParam(required = false) @Nullable List<String> media,
        @RequestParam(defaultValue = "false") boolean automod,
        @RequestParam(defaultValue = "newest") String sort,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PaginatedTicketsResponse response = ticketSearchService.searchTickets(
            server, page, limit, search, status, type, author, labels, assignee, media, automod, sort);
        return ResponseEntity.ok(PanelTicketProtoMapper.toPaginatedTicketsResponse(response));
    }

    @PostMapping("/bulk")
    @RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.TICKET_CLOSE_ALL)
    public ResponseEntity<BulkTicketUpdateResponse> bulkUpdateTickets(
        @RequestBody gg.modl.proto.modl.v1.BulkTicketUpdateRequest bulkRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        BulkTicketUpdateRequest command = PanelTicketProtoMapper.fromBulkTicketUpdateRequest(bulkRequest);
        if (command.ticketIds() == null || command.ticketIds().isEmpty()) {
            throw new ValidationException("No ticket IDs provided");
        }
        int updatedCount = ticketService.bulkUpdateTickets(server, command, staffEmail);
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS);
        return ResponseEntity.ok(PanelTicketProtoMapper.toBulkTicketUpdateResponse(
            updatedCount, "Successfully updated " + updatedCount + " tickets"));
    }

    @GetMapping("/media")
    public TicketsMediaResponse ticketsMedia(@RequestParam(name = "ids", defaultValue = "") List<String> ids,
                                             HttpServletRequest request) {
        return PanelTicketProtoMapper.toTicketsMedia(visibility.mediaVisibleTo(
            RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), ticketMedia.of(ids)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<gg.modl.proto.modl.v1.TicketResponse> getTicket(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        Ticket stored = ticketService.requireTicket(id);
        TicketResponse ticket = ticketService.toResponse(server, stored);
        if (!staffEmail.isBlank()) {
            subscriptionService.markTicketAsRead(server, id, staffEmail);
        }
        reportTranscription.reportOpened(server, staffEmail, stored, ticket.media());

        return ResponseEntity.ok(PanelTicketProtoMapper.toTicketResponse(visibility.visibleTo(server, staffEmail, ticket)));
    }

    @PatchMapping("/{id}")
    @RequiresPanelPermission(PermissionService.TICKET_VIEW_ALL)
    public ResponseEntity<gg.modl.proto.modl.v1.TicketResponse> updateTicket(
        @PathVariable String id,
        @RequestBody gg.modl.proto.modl.v1.UpdateTicketRequest updateRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        UpdateTicketRequest command = PanelTicketProtoMapper.fromUpdateTicketRequest(
            updateRequest, sessionAuthor(server, request));
        if (command.newNote() != null) {
            noteRateLimit.takeOne(staffEmail, clientIpResolver.resolveNetwork(request));
        }
        TicketResponse ticket = ticketService.updateTicket(server, id, command, staffEmail);
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, ticket.id());
        return ResponseEntity.ok(PanelTicketProtoMapper.toTicketResponse(visibility.visibleTo(server, staffEmail, ticket)));
    }

    @PostMapping("/{id}/notes")
    @RequiresPanelPermission(PermissionService.TICKET_VIEW_ALL)
    public ResponseEntity<TicketNote> addNote(
        @PathVariable String id,
        @RequestBody AddNoteRequest noteRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        gg.modl.backend.ticket.data.TicketNote note =
            ticketReplyService.addNote(server, id,
                PanelTicketProtoMapper.fromAddNoteRequest(noteRequest), sessionAuthor(server, request), staffEmail);
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.status(HttpStatus.CREATED).body(PanelTicketProtoMapper.toTicketNoteResponse(note));
    }

    @PostMapping("/{id}/replies")
    public ResponseEntity<AddTicketReplyResponse> addReply(
        @PathVariable String id,
        @RequestBody AddReplyRequest replyRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String staffEmail = RequestUtil.requireSessionEmail(request);

        gg.modl.backend.ticket.dto.request.AddReplyRequest command =
            PanelTicketProtoMapper.fromAddReplyRequest(replyRequest, sessionAuthor(server, request));
        TicketReply reply = ticketService.reply(server, id, command, staffEmail);
        subscriptionService.ensureSubscription(server, id, staffEmail);

        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.status(HttpStatus.CREATED).body(PanelTicketProtoMapper.toAddReplyResponse(reply));
    }

    @PostMapping("/{id}/tags")
    @RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.TICKET_MANAGE_TAGS)
    public ResponseEntity<TicketTagsResponse> addTag(
        @PathVariable String id,
        @RequestBody AddTagRequest tagRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);

        List<String> tags = ticketReplyService.addTag(server, id, tagRequest.getTag(), RequestUtil.requireSessionEmail(request));
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.ok(PanelTicketProtoMapper.toTagsResponse(tags));
    }

    @DeleteMapping("/{id}/tags/{tag}")
    @RequiresPanelPermission(view = PermissionService.TICKET_VIEW_ALL, modify = PermissionService.TICKET_MANAGE_TAGS)
    public ResponseEntity<TicketTagsResponse> removeTag(
        @PathVariable String id,
        @PathVariable String tag,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);

        List<String> tags = ticketReplyService.removeTag(server, id, tag, RequestUtil.requireSessionEmail(request));
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.ok(PanelTicketProtoMapper.toTagsResponse(tags));
    }

    @GetMapping("/assignable-staff")
    @RequiresPanelPermission(PermissionService.TICKET_REPLY_ALL)
    public AssignableStaffResponse assignableStaff(HttpServletRequest request) {
        return PanelTicketProtoMapper.toAssignableStaff(assignmentService.assignableStaff(RequestUtil.getRequestServer(request)));
    }

    @PutMapping("/{id}/assignees/self")
    public ResponseEntity<TicketAssignees> assignSelf(@PathVariable String id, HttpServletRequest request) {
        return ResponseEntity.ok(PanelTicketProtoMapper.toAssignees(assignmentService.assignSelf(
            RequestUtil.getRequestServer(request), id, RequestUtil.requireSessionEmail(request))));
    }

    @DeleteMapping("/{id}/assignees/self")
    public ResponseEntity<TicketAssignees> unassignSelf(@PathVariable String id, HttpServletRequest request) {
        return ResponseEntity.ok(PanelTicketProtoMapper.toAssignees(assignmentService.unassignSelf(
            RequestUtil.getRequestServer(request), id, RequestUtil.requireSessionEmail(request))));
    }

    @GetMapping("/player/{uuid}")
    public ResponseEntity<PlayerTicketsResponse> getTicketsByPlayer(
        @PathVariable String uuid,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelTicketProtoMapper.toPlayerTicketsResponse(ticketSearchService.getTicketsByPlayer(server, uuid)));
    }

    @PostMapping("/{id}/ai-suggestion/apply")
    @RequiresPanelPermission(PermissionService.TICKET_VIEW_ALL)
    public ResponseEntity<AISuggestionActionResponse> applyAiSuggestion(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        aiTicketAnalysisService.applyAISuggestion(server, id, RequestUtil.requireSessionEmail(request));
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.ok(AISuggestionActionResponse.getDefaultInstance());
    }

    @PostMapping("/{id}/ai-suggestion/dismiss")
    @RequiresPanelPermission(PermissionService.TICKET_VIEW_ALL)
    public ResponseEntity<AISuggestionActionResponse> dismissAiSuggestion(
        @PathVariable String id,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        aiTicketAnalysisService.dismissAISuggestion(server, id, RequestUtil.requireSessionEmail(request));
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, id);
        return ResponseEntity.ok(AISuggestionActionResponse.getDefaultInstance());
    }

    private TicketAuthor sessionAuthor(Server server, HttpServletRequest request) {
        return TicketAuthor.of(issuerNameResolver.panelIssuer(server, RequestUtil.requireSessionEmail(request)));
    }
}
