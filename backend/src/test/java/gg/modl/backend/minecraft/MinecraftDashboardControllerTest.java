package gg.modl.backend.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.dashboard.controller.MinecraftDashboardController;
import gg.modl.backend.dashboard.dto.response.MinecraftDashboardStatsResponse;
import gg.modl.backend.dashboard.service.DashboardService;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.TestServers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;

class MinecraftDashboardControllerTest {
    private final DashboardService dashboardService = mock(DashboardService.class);
    private final Server server = TestServers.server("Demo", "admin@example.com");
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MinecraftDashboardController(dashboardService))
        .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
        .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
        .build();

    @Test
    void theStatsAnswerNamesEveryNumber() throws Exception {
        when(dashboardService.getMinecraftStats(server))
            .thenReturn(new MinecraftDashboardStatsResponse(1, 2, 3, 4, 5, 6, 11, 22));

        MvcResult result = mockMvc.perform(get(RESTMappingV1.MINECRAFT_DASHBOARD + "/stats").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode expected = ApplicationJson.MAPPER.readTree("""
            {"status":200,"stats":{"unresolvedReports":1,"unresolvedTickets":2,"onlineStaff":3,"onlinePlayers":4,
             "activeBans":5,"activeMutes":6,"totalActivePunishments":11,"totalPlayers":22}}""");
        assertEquals(expected, ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray()));
    }
}
