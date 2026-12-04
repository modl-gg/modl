package gg.modl.backend.ticket.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.service.MemberRequestPolicy;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.backend.ticket.service.MinecraftTicketService.MinecraftTicketClaimResult;
import gg.modl.backend.ticket.service.MinecraftTicketService.MinecraftTicketClaimStatus;
import gg.modl.backend.ticket.service.MinecraftTicketService.ReportOperationResult;
import gg.modl.backend.ticket.service.MinecraftTicketService.ReportOperationStatus;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftTicketV1ErrorBodyTest {
    private static final String CLAIM_BODY =
        "{\"playerUuid\":\"0b5f4a2e-1c3d-4e5f-8a9b-0c1d2e3f4a5b\",\"playerName\":\"Steve\"}";
    private static final String DISMISS_BODY = "{\"dismissedBy\":\"Moderator\",\"console\":true}";
    private static final String RESOLVE_BODY = "{\"resolvedBy\":\"Moderator\",\"punishmentId\":\"p-1\",\"console\":true}";

    private MinecraftTicketService ticketService;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        ticketService = mock(MinecraftTicketService.class);
        server = TestServers.server("Demo", "admin@example.com");

        mockMvc = MockMvcBuilders
            .standaloneSetup(
                new MinecraftTicketsController(ticketService, mock(AITicketAnalysisService.class),
                    new MemberRequestPolicy(mock(ReplayRepository.class))),
                new MinecraftReportsController(ticketService))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void anUnknownTicketAnswersTheCodedNotFoundBody() throws Exception {
        when(ticketService.getMinecraftTicket(server, "missing")).thenReturn(Optional.empty());

        expectError(mockMvc.perform(get(RESTMappingV1.MINECRAFT_TICKETS + "/missing")),
            404, "NOT_FOUND", MinecraftTicketRefusals.TICKET_NOT_FOUND);
    }

    @Test
    void claimingAnUnknownTicketAnswersTheCodedNotFoundBody() throws Exception {
        when(ticketService.claimMinecraftTicket(eq(server), eq("missing"), any()))
            .thenReturn(new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.NOT_FOUND, null));

        expectError(mockMvc.perform(post(RESTMappingV1.MINECRAFT_TICKETS + "/missing/claim")
                .contentType(MediaType.APPLICATION_JSON)
                .content(CLAIM_BODY)),
            404, "NOT_FOUND", MinecraftTicketRefusals.TICKET_NOT_FOUND);
    }

    @Test
    void claimingALinkedTicketAnswersTheCodedConflictBody() throws Exception {
        when(ticketService.claimMinecraftTicket(eq(server), eq("t-1"), any()))
            .thenReturn(new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.ALREADY_LINKED, null));

        expectError(mockMvc.perform(post(RESTMappingV1.MINECRAFT_TICKETS + "/t-1/claim")
                .contentType(MediaType.APPLICATION_JSON)
                .content(CLAIM_BODY)),
            409, MinecraftTicketRefusals.ALREADY_LINKED_CODE, MinecraftTicketRefusals.ALREADY_LINKED);
    }

    @Test
    void dismissingAnUnknownReportAnswersTheCodedNotFoundBody() throws Exception {
        when(ticketService.dismissMinecraftReport(eq(server), eq("missing"), any(), any(), any()))
            .thenReturn(new ReportOperationResult(ReportOperationStatus.NOT_FOUND, null));

        expectError(mockMvc.perform(post(RESTMappingV1.MINECRAFT_REPORTS + "/missing/dismiss")
                .contentType(MediaType.APPLICATION_JSON)
                .content(DISMISS_BODY)),
            404, "NOT_FOUND", MinecraftTicketRefusals.REPORT_NOT_FOUND);
    }

    @Test
    void resolvingAnUnknownReportAnswersTheCodedNotFoundBody() throws Exception {
        when(ticketService.resolveMinecraftReport(eq(server), eq("missing"), any(), any(), any(), any()))
            .thenReturn(new ReportOperationResult(ReportOperationStatus.NOT_FOUND, null));

        expectError(mockMvc.perform(post(RESTMappingV1.MINECRAFT_REPORTS + "/missing/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(RESOLVE_BODY)),
            404, "NOT_FOUND", MinecraftTicketRefusals.REPORT_NOT_FOUND);
    }

    private static void expectError(ResultActions result, int status, String code, String message) throws Exception {
        result.andExpect(status().is(status))
            .andExpect(jsonPath("$.status").value(status))
            .andExpect(jsonPath("$.error").value(message))
            .andExpect(jsonPath("$.message").value(message))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.success").doesNotExist());
    }
}
