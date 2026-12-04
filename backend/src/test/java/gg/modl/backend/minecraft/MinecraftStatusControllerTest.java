package gg.modl.backend.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.status.StatusItem;
import gg.modl.backend.status.SupportReport;
import gg.modl.backend.status.SupportReportService;
import gg.modl.backend.status.controller.MinecraftStatusController;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.proto.modl.v1.StatusLevel;
import gg.modl.proto.modl.v1.StatusReportResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;

class MinecraftStatusControllerTest {
    private static final Instant GENERATED_AT = Instant.parse("2026-06-15T14:00:00Z");

    private SupportReport report;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SupportReportService reports = mock(SupportReportService.class);
        report = new SupportReport(List.of(StatusItem.STORAGE_TRANSFER.warning("moving to S3: 1 copied, 0 already there, 0 failed")),
            GENERATED_AT);
        when(reports.report()).thenReturn(report);

        mockMvc = MockMvcBuilders.standaloneSetup(new MinecraftStatusController(reports))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoBinaryHttpMessageConverter(), new ProtoJsonHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .build();
    }

    @Test
    void v3StatusReturnsTheProtoReport() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV3.PREFIX_MINECRAFT + "/status")
                .accept(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF))
            .andReturn();

        StatusReportResponse response = StatusReportResponse.parseFrom(result.getResponse().getContentAsByteArray());
        assertEquals(report.render(), response.getReport());
        assertEquals(GENERATED_AT.getEpochSecond(), response.getGeneratedAt().getSeconds());
        assertEquals(1, response.getEntriesCount());
        assertEquals(StatusItem.STORAGE_TRANSFER.key(), response.getEntries(0).getKey());
        assertEquals("storage", response.getEntries(0).getSection());
        assertEquals(StatusLevel.STATUS_LEVEL_WARNING, response.getEntries(0).getLevel());
    }

    @Test
    void v1StatusKeepsItsJsonShape() throws Exception {
        MvcResult result = mockMvc.perform(get(RESTMappingV1.MINECRAFT_STATUS).accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andReturn();

        JsonNode json = ApplicationJson.MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(report.render(), json.get("report").asString());
        assertEquals("warning", json.get("entries").get(0).get("level").asString());
        assertEquals(StatusItem.STORAGE_TRANSFER.key(), json.get("entries").get(0).get("key").asString());
        assertEquals(GENERATED_AT.toEpochMilli(), json.get("generatedAt").asLong());
    }
}
