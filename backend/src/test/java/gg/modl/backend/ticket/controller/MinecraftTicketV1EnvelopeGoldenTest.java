package gg.modl.backend.ticket.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.request.DismissReportRequest;
import gg.modl.backend.ticket.dto.request.MinecraftClaimTicketRequest;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import gg.modl.backend.ticket.dto.request.MinecraftTicketsByIdsRequest;
import gg.modl.backend.ticket.dto.request.ResolveReportRequest;
import gg.modl.backend.ticket.dto.response.MinecraftTicketDetailView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketLookupView;
import gg.modl.backend.ticket.dto.response.MinecraftV1Response;
import gg.modl.backend.ticket.repository.ListedTicket;
import gg.modl.backend.ticket.repository.ThreadDigest;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.serverkey.service.MemberRequestPolicy;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

class MinecraftTicketV1EnvelopeGoldenTest {


    private MinecraftTicketService ticketService;
    private AITicketAnalysisService aiService;
    private MinecraftTicketsController ticketsController;
    private MinecraftReportsController reportsController;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        ticketService = mock(MinecraftTicketService.class);
        aiService = mock(AITicketAnalysisService.class);
        ticketsController = new MinecraftTicketsController(ticketService, aiService, new MemberRequestPolicy(mock(ReplayRepository.class)));
        reportsController = new MinecraftReportsController(ticketService);
        request = mock(HttpServletRequest.class);
        when(request.getAttribute(RequestAttribute.SERVER)).thenReturn(mock(Server.class));
    }

    @Test
    void createTicketRendersFrozenSuccessEnvelope() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getId()).thenReturn("ticket-1");
        MinecraftCreateTicketRequest createRequest = mock(MinecraftCreateTicketRequest.class);
        when(createRequest.type()).thenReturn("bug");
        when(ticketService.createMinecraftTicket(any(), eq(createRequest))).thenReturn(ticket);

        ResponseEntity<MinecraftV1Response> response = ticketsController.createTicket(createRequest, request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"ticketId\":\"ticket-1\",\"message\":\"Ticket created successfully\"}");
    }

    @Test
    void createTicketCarriesTheKeyedPublicLinkWhenAvailable() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getId()).thenReturn("ticket-1");
        MinecraftCreateTicketRequest createRequest = mock(MinecraftCreateTicketRequest.class);
        when(createRequest.type()).thenReturn("bug");
        when(ticketService.createMinecraftTicket(any(), eq(createRequest))).thenReturn(ticket);
        when(ticketService.publicUrl(ticket)).thenReturn("https://panel.example.com/ticket/ticket-1?key=k");

        ResponseEntity<MinecraftV1Response> response = ticketsController.createTicket(createRequest, request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"ticketId\":\"ticket-1\",\"message\":\"Ticket created successfully\","
                + "\"publicUrl\":\"https://panel.example.com/ticket/ticket-1?key=k\"}");
    }

    @Test
    void createUnfinishedTicketRendersFrozenSuccessEnvelope() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getId()).thenReturn("ticket-1");
        MinecraftCreateTicketRequest createRequest = mock(MinecraftCreateTicketRequest.class);
        when(ticketService.createUnfinishedMinecraftTicket(any(), eq(createRequest))).thenReturn(ticket);

        ResponseEntity<MinecraftV1Response> response = ticketsController.createUnfinishedTicket(createRequest, request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"ticketId\":\"ticket-1\","
                + "\"message\":\"Ticket draft created - complete the form on the panel\"}");
    }

    @Test
    void getAllTicketsRendersEmptyTicketsEnvelope() throws Exception {
        when(ticketService.getMinecraftTickets(any(), any(), any(), anyInt())).thenReturn(List.of());

        ResponseEntity<MinecraftV1Response> response = ticketsController.getAllTickets(null, null, 50, request);

        assertEnvelope(response, 200, "{\"status\":200,\"tickets\":[]}");
    }

    @Test
    void getTicketFoundWrapsDetailInEnvelope() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticketService.getMinecraftTicket(any(), eq("ticket-1"))).thenReturn(Optional.of(ticket));
        when(ticketService.toTicketDetail(ticket)).thenReturn(new MinecraftTicketDetailView(
            "ticket-1", null, null, null, null, null, null, null, List.of(), null, null,
            false, List.of(), List.of(), null));

        ResponseEntity<MinecraftV1Response> response = ticketsController.getTicket("ticket-1", request);

        assertEquals(200, response.getStatusCode().value());
        JsonNode body = ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(response.getBody()));
        assertEquals(200, body.get("status").asInt());
        assertEquals("ticket-1", body.get("ticket").get("id").asString());
    }

    @Test
    void getTicketNotFoundRendersFrozenErrorBody() throws Exception {
        when(ticketService.getMinecraftTicket(any(), eq("missing"))).thenReturn(Optional.empty());

        ResponseEntity<MinecraftV1Response> response = ticketsController.getTicket("missing", request);

        assertEnvelope(response, 404, "{\"status\":404,\"message\":\"Ticket not found\"}");
    }

    @Test
    void getPlayerTicketsRendersEmptyTicketsEnvelope() throws Exception {
        when(ticketService.getMinecraftTicketsByCreator(any(), any(), anyInt())).thenReturn(List.of());

        ResponseEntity<MinecraftV1Response> response = ticketsController.getPlayerTickets("uuid", request);

        assertEnvelope(response, 200, "{\"status\":200,\"tickets\":[]}");
    }

    @Test
    void claimTicketNotFoundRendersFrozenEnvelope() throws Exception {
        when(ticketService.claimMinecraftTicket(any(), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketService.MinecraftTicketClaimResult(
                MinecraftTicketService.MinecraftTicketClaimStatus.NOT_FOUND, null));

        ResponseEntity<MinecraftV1Response> response = ticketsController.claimTicket(
            "t-1", mock(MinecraftClaimTicketRequest.class), request);

        assertEnvelope(response, 404, "{\"status\":404,\"success\":false,\"message\":\"Ticket not found\"}");
    }

    @Test
    void claimTicketAlreadyLinkedRendersFrozenConflictEnvelope() throws Exception {
        when(ticketService.claimMinecraftTicket(any(), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketService.MinecraftTicketClaimResult(
                MinecraftTicketService.MinecraftTicketClaimStatus.ALREADY_LINKED, null));

        ResponseEntity<MinecraftV1Response> response = ticketsController.claimTicket(
            "t-1", mock(MinecraftClaimTicketRequest.class), request);

        assertEnvelope(response, 409,
            "{\"status\":409,\"success\":false,\"message\":\"Ticket is already linked to a Minecraft account\"}");
    }

    @Test
    void claimTicketSuccessIncludesSubjectWhenPresent() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getSubject()).thenReturn("Help me");
        when(ticketService.claimMinecraftTicket(any(), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketService.MinecraftTicketClaimResult(
                MinecraftTicketService.MinecraftTicketClaimStatus.SUCCESS, ticket));

        ResponseEntity<MinecraftV1Response> response = ticketsController.claimTicket(
            "t-1", mock(MinecraftClaimTicketRequest.class), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"message\":\"Ticket successfully linked to your account\","
                + "\"ticketId\":\"t-1\",\"subject\":\"Help me\"}");
    }

    @Test
    void claimTicketSuccessCarriesTheKeyedPublicLink() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getSubject()).thenReturn("Help me");
        when(ticketService.claimMinecraftTicket(any(), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketService.MinecraftTicketClaimResult(
                MinecraftTicketService.MinecraftTicketClaimStatus.SUCCESS, ticket));
        when(ticketService.publicUrl(ticket)).thenReturn("https://panel.example.com/ticket/t-1?key=k");

        ResponseEntity<MinecraftV1Response> response = ticketsController.claimTicket(
            "t-1", mock(MinecraftClaimTicketRequest.class), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"message\":\"Ticket successfully linked to your account\","
                + "\"ticketId\":\"t-1\",\"subject\":\"Help me\",\"publicUrl\":\"https://panel.example.com/ticket/t-1?key=k\"}");
    }

    @Test
    void claimTicketSuccessOmitsSubjectWhenAbsent() throws Exception {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getSubject()).thenReturn(null);
        when(ticketService.claimMinecraftTicket(any(), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketService.MinecraftTicketClaimResult(
                MinecraftTicketService.MinecraftTicketClaimStatus.SUCCESS, ticket));

        ResponseEntity<MinecraftV1Response> response = ticketsController.claimTicket(
            "t-1", mock(MinecraftClaimTicketRequest.class), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"message\":\"Ticket successfully linked to your account\","
                + "\"ticketId\":\"t-1\"}");
    }

    @Test
    void getTicketsByIdsWrapsTheFoundTicketsInTheLookupEnvelope() throws Exception {
        ListedTicket listed = new ListedTicket(mock(Ticket.class), ThreadDigest.EMPTY);
        when(ticketService.getMinecraftTicketsByIds(any(), eq(List.of("t-1")))).thenReturn(List.of(listed));
        when(ticketService.toTicketLookupItem(listed)).thenReturn(new MinecraftTicketLookupView(
            "t-1", "support", "support", "Help me", "Open", "Steve", "uuid-1",
            Instant.parse("2026-06-15T14:00:00Z"), "First message"));

        ResponseEntity<MinecraftV1Response> response = ticketsController.getTicketsByIds(
            new MinecraftTicketsByIdsRequest(List.of("t-1")), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"tickets\":[{\"id\":\"t-1\",\"type\":\"support\",\"category\":\"support\","
                + "\"subject\":\"Help me\",\"status\":\"Open\",\"playerName\":\"Steve\",\"playerUuid\":\"uuid-1\","
                + "\"createdAt\":\"2026-06-15T14:00:00.000Z\",\"firstReplyContent\":\"First message\"}]}");
    }

    @Test
    void getAllReportsRendersEmptyReportsEnvelope() throws Exception {
        when(ticketService.getMinecraftReports(any(), any(), anyInt())).thenReturn(List.of());

        ResponseEntity<MinecraftV1Response> response = reportsController.getAllReports("open", 50, request);

        assertEnvelope(response, 200, "{\"status\":200,\"reports\":[]}");
    }

    @Test
    void dismissReportSuccessRendersFrozenEnvelope() throws Exception {
        when(ticketService.dismissMinecraftReport(any(), eq("r-1"), any(), any(), any()))
            .thenReturn(new MinecraftTicketService.ReportOperationResult(
                MinecraftTicketService.ReportOperationStatus.SUCCESS, null));

        ResponseEntity<MinecraftV1Response> response = reportsController.dismissReport(
            "r-1", new DismissReportRequest("Moderator", null, null, true), request);

        assertEnvelope(response, 200, "{\"status\":200,\"success\":true,\"message\":\"Report dismissed\"}");
    }

    @Test
    void dismissReportNotFoundRendersFrozenErrorBody() throws Exception {
        when(ticketService.dismissMinecraftReport(any(), eq("r-1"), any(), any(), any()))
            .thenReturn(new MinecraftTicketService.ReportOperationResult(
                MinecraftTicketService.ReportOperationStatus.NOT_FOUND, null));

        ResponseEntity<MinecraftV1Response> response = reportsController.dismissReport(
            "r-1", new DismissReportRequest("Moderator", null, null, true), request);

        assertEnvelope(response, 404, "{\"status\":404,\"message\":\"Report not found\"}");
    }

    @Test
    void resolveReportSuccessRendersFrozenEnvelope() throws Exception {
        when(ticketService.resolveMinecraftReport(any(), eq("r-1"), any(), eq("Mod"), any(), eq("p-1")))
            .thenReturn(new MinecraftTicketService.ReportOperationResult(
                MinecraftTicketService.ReportOperationStatus.SUCCESS, null));

        ResponseEntity<MinecraftV1Response> response = reportsController.resolveReport(
            "r-1", new ResolveReportRequest("Mod", null, "p-1", null, true), request);

        assertEnvelope(response, 200, "{\"status\":200,\"success\":true,\"message\":\"Report resolved\"}");
    }

    @Test
    void getPlayerReportsRendersEmptyReportsEnvelope() throws Exception {
        when(ticketService.getMinecraftReportsForPlayer(any(), any(), any(), anyInt())).thenReturn(List.of());

        ResponseEntity<MinecraftV1Response> response = reportsController.getPlayerReports("uuid", "all", 50, request);

        assertEnvelope(response, 200, "{\"status\":200,\"reports\":[]}");
    }

    private void assertEnvelope(ResponseEntity<MinecraftV1Response> response, int status, String expectedJson) throws Exception {
        assertEquals(status, response.getStatusCode().value());
        assertEquals(ApplicationJson.MAPPER.readTree(expectedJson), ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(response.getBody())));
    }
}
