package gg.modl.backend.minecraft;

import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoValidationAdvice;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.controller.MinecraftReportsV3Controller;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.DismissReportRequest;
import gg.modl.proto.modl.v1.MinecraftReportOperationResponse;
import gg.modl.proto.modl.v1.ReportsResponse;
import gg.modl.proto.modl.v1.ResolveReportRequest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MinecraftReportsV3ControllerTest {
    private static final String PLAYER_UUID = "11111111-2222-3333-4444-555555555555";

    private MinecraftTicketService ticketService;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        ticketService = mock(MinecraftTicketService.class);
        server = TestServers.server("Demo", "admin@example.com");

        mockMvc = MockMvcBuilders.standaloneSetup(new MinecraftReportsV3Controller(ticketService))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new ProtoValidationAdvice())
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter())
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void v3ReportsListReturnsBinaryReportsResponse() throws Exception {
        when(ticketService.getMinecraftReports(server, "open", "player", 25)).thenReturn(List.of(report()));

        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/reports")
                .param("status", "open")
                .param("type", "player")
                .param("limit", "25")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ReportsResponse response = ReportsResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertEquals(1, response.getReportsCount());
        assertEquals("report-1", response.getReports(0).getId());
        assertEquals("player", response.getReports(0).getType());
        assertEquals("Reporter", response.getReports(0).getReporterName());
        assertEquals(PLAYER_UUID, response.getReports(0).getReportedPlayerUuid());
        assertEquals("https://cdn.example/replay.modlreplay", response.getReports(0).getReplayUrl());
        assertEquals(1, response.getReports(0).getAssignedToCount());
        assertEquals(1, response.getReports(0).getChatMessagesCount());
        verify(ticketService).getMinecraftReports(same(server), eq("open"), eq("player"), eq(25));
    }

    @Test
    void v3PlayerReportsMapsStatusAndLimit() throws Exception {
        when(ticketService.getMinecraftReportsForPlayer(server, PLAYER_UUID, "all", null, 50)).thenReturn(List.of(report()));

        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/reports/player/" + PLAYER_UUID)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ReportsResponse response = ReportsResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(200, response.getStatus());
        assertEquals(1, response.getReportsCount());
        verify(ticketService).getMinecraftReportsForPlayer(same(server), eq(PLAYER_UUID), eq("all"), isNull(), eq(50));
    }

    @Test
    void v3DismissReportMapsRequestAndSuccessResponse() throws Exception {
        when(ticketService.dismissMinecraftReport(same(server), eq("report-1"), any(), eq("Mod"), eq("Insufficient evidence")))
            .thenReturn(successResult());

        DismissReportRequest request = DismissReportRequest.newBuilder()
            .setDismissedBy("Mod")
            .setReason("Insufficient evidence")
            .setIssuerId("staff-7")
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/dismiss")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftReportOperationResponse response = MinecraftReportOperationResponse.parseFrom(
            result.getResponse().getContentAsByteArray()
        );
        assertEquals(200, response.getStatus());
        assertTrue(response.getSuccess());
        assertEquals("Report dismissed", response.getMessage());
        verify(ticketService).dismissMinecraftReport(same(server), eq("report-1"),
            argThat(issuer -> "staff-7".equals(issuer.staffId())), eq("Mod"), eq("Insufficient evidence"));
    }

    @Test
    void v3DismissReportWithoutAnIssuerIsRefusedBeforeTheServiceCall() throws Exception {
        DismissReportRequest request = DismissReportRequest.newBuilder().setDismissedBy("Mod").build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/dismiss")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(MinecraftIssuer.ISSUER_REQUIRED, error.getCode());
        verifyNoInteractions(ticketService);
    }

    @Test
    void v3DismissReportFromTheConsoleIsMarkedExplicitly() throws Exception {
        when(ticketService.dismissMinecraftReport(same(server), eq("report-1"), any(), eq("Console"), isNull()))
            .thenReturn(successResult());
        DismissReportRequest request = DismissReportRequest.newBuilder().setDismissedBy("Console").setConsole(true).build();

        mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/dismiss")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk());

        verify(ticketService).dismissMinecraftReport(same(server), eq("report-1"), argThat(MinecraftIssuer::isConsole),
            eq("Console"), isNull());
    }

    @Test
    void v3ResolveReportMapsRequestAndSuccessResponse() throws Exception {
        when(ticketService.resolveMinecraftReport(same(server), eq("report-1"), any(), eq("Mod"), eq("Accepted"), eq("punishment-1")))
            .thenReturn(successResult());

        ResolveReportRequest request = ResolveReportRequest.newBuilder()
            .setResolvedBy("Mod")
            .setResolution("Accepted")
            .setPunishmentId("punishment-1")
            .setConsole(true)
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/resolve")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        MinecraftReportOperationResponse response = MinecraftReportOperationResponse.parseFrom(
            result.getResponse().getContentAsByteArray()
        );
        assertEquals(200, response.getStatus());
        assertTrue(response.getSuccess());
        assertEquals("Report resolved", response.getMessage());
        verify(ticketService).resolveMinecraftReport(same(server), eq("report-1"), argThat(MinecraftIssuer::isConsole), eq("Mod"),
            eq("Accepted"), eq("punishment-1"));
    }

    @Test
    void v3ResolveReportAcceptsAnImportedPunishmentIdLongerThan32Characters() throws Exception {
        String importedId = "bansystem-0123456789abcdef-1700000000000";
        when(ticketService.resolveMinecraftReport(same(server), eq("report-1"), any(), eq("Mod"), eq(""), eq(importedId)))
            .thenReturn(successResult());
        ResolveReportRequest request = ResolveReportRequest.newBuilder()
            .setResolvedBy("Mod")
            .setPunishmentId(importedId)
            .setConsole(true)
            .build();

        mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/resolve")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk());

        verify(ticketService).resolveMinecraftReport(same(server), eq("report-1"), argThat(MinecraftIssuer::isConsole), eq("Mod"),
            eq(""), eq(importedId));
    }

    @Test
    void v3ResolveReportWithoutAnIssuerIsRefusedBeforeTheServiceCall() throws Exception {
        ResolveReportRequest request = ResolveReportRequest.newBuilder()
            .setResolvedBy("Mod")
            .setPunishmentId("punishment-1")
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/resolve")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andReturn();

        assertEquals(MinecraftIssuer.ISSUER_REQUIRED, ApiError.parseFrom(result.getResponse().getContentAsByteArray()).getCode());
        verifyNoInteractions(ticketService);
    }

    @Test
    void v3ResolveReportPassesTheNamedStaffMemberToTheService() throws Exception {
        when(ticketService.resolveMinecraftReport(same(server), eq("report-1"), any(), eq("Mod"), eq(""), eq("punishment-1")))
            .thenReturn(successResult());
        ResolveReportRequest request = ResolveReportRequest.newBuilder()
            .setResolvedBy("Mod")
            .setPunishmentId("punishment-1")
            .setIssuerId("staff-7")
            .build();

        mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/resolve")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isOk());

        verify(ticketService).resolveMinecraftReport(same(server), eq("report-1"),
            argThat(issuer -> "staff-7".equals(issuer.staffId())), eq("Mod"), eq(""), eq("punishment-1"));
    }

    @Test
    void v3DismissOfAMissingReportAnswersAnApiErrorWithTheNotFoundCode() throws Exception {
        when(ticketService.dismissMinecraftReport(same(server), eq("missing"), any(), eq("Mod"), isNull()))
            .thenReturn(new MinecraftTicketService.ReportOperationResult(
                MinecraftTicketService.ReportOperationStatus.NOT_FOUND,
                null
            ));
        DismissReportRequest request = DismissReportRequest.newBuilder().setDismissedBy("Mod").setConsole(true).build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/missing/dismiss")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(404, error.getStatusCode());
        assertEquals("NOT_FOUND", error.getCode());
        assertEquals("Report not found", error.getMessage());
    }

    @Test
    void theReportAssignRouteNoLongerExists() throws Exception {
        mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/assign")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(new byte[0]))
            .andExpect(status().is4xxClientError());

        verifyNoInteractions(ticketService);
    }

    @Test
    void v3DismissReportValidationFailureReturnsBinaryApiErrorBeforeServiceCall() throws Exception {
        DismissReportRequest request = DismissReportRequest.newBuilder()
            .setReason("missing staff name")
            .build();

        MvcResult result = mockMvc.perform(post(RESTMappingV3.PREFIX_MINECRAFT + "/reports/report-1/dismiss")
                .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                .content(request.toByteArray()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        ApiError error = ApiError.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(400, error.getStatusCode());
        assertEquals("INVALID_ARGUMENT", error.getCode());
        verifyNoInteractions(ticketService);
    }

    private static MinecraftTicketService.ReportOperationResult successResult() {
        return new MinecraftTicketService.ReportOperationResult(
            MinecraftTicketService.ReportOperationStatus.SUCCESS,
            null
        );
    }

    private static MinecraftReportView report() {
        return new MinecraftReportView(
            "report-1",
            "player",
            "Reporter",
            "22222222-3333-4444-5555-666666666666",
            PLAYER_UUID,
            "BadPlayer",
            "Rule break",
            "Evidence body",
            "open",
            "normal",
            Instant.ofEpochMilli(1_700_000_000_000L),
            List.of("Mod"),
            List.of(Ticket.ChatMessage.builder().content("hello").timestamp(Instant.ofEpochMilli(1_700_000_000_001L)).build()),
            "https://cdn.example/replay.modlreplay"
        );
    }
}
