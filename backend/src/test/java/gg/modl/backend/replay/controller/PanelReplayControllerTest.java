package gg.modl.backend.replay.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.replay.dto.PanelReplayView;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.ResourceRegionHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PanelReplayControllerTest {
    private static final String STAFF_EMAIL = "staff@example.com";

    private final Server server = TestServers.server("server", "owner@example.com");
    private ReplayService replayService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        replayService = mock(ReplayService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PanelReplayController(replayService, new ReplayProtoMapper()))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ProtoBinaryHttpMessageConverter(),
                new ResourceHttpMessageConverter(), new ResourceRegionHttpMessageConverter(), new JacksonJsonHttpMessageConverter())
            .build();
    }

    @Test
    void aStoredReplayAnswersWithItsFormatVersionAndFileUrl() throws Exception {
        when(replayService.getPanelReplay("r1")).thenReturn(Optional.of(new PanelReplayView("r1", "26.1.2", MediaStatus.COMPLETE, 2048L, 1000L,
            "00000000-0000-0000-0000-000000000001", "Target", List.of(label()), "/v1/storage/objects/modl_instance/replays/x.modlreplay", 5)));

        mockMvc.perform(get(RESTMappingV1.PANEL_REPLAYS + "/r1").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.replayId").value("r1"))
            .andExpect(jsonPath("$.formatVersion").value(5))
            .andExpect(jsonPath("$.targetName").value("Target"))
            .andExpect(jsonPath("$.status").value("COMPLETE"))
            .andExpect(jsonPath("$.labels[0].uuid").value("00000000-0000-0000-0000-000000000001"))
            .andExpect(jsonPath("$.labels[0].verdict").value("cheating"))
            .andExpect(jsonPath("$.labels[0].cheats[0].type").value("movement"))
            .andExpect(jsonPath("$.labels[0].cheats[0].timeRanges[0].endMs").value("2500"))
            .andExpect(jsonPath("$.replayUrl").value("/v1/storage/objects/modl_instance/replays/x.modlreplay"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bytes=2-5", "bytes=9-9,8-8,7-7"})
    void theReplayFileStreamsWholeForAnyRangeAndIsNeverCached(String range) throws Exception {
        ReplayFiles files = ReplayFiles.served("0123456789");
        when(replayService.completedFile("r1")).thenReturn(Optional.of(files.file()));

        mockMvc.perform(get(RESTMappingV1.PANEL_REPLAYS + "/r1/file").header(HttpHeaders.RANGE, range))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store, private"))
            .andExpect(header().doesNotExist(HttpHeaders.ACCEPT_RANGES))
            .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, 10L))
            .andExpect(content().bytes("0123456789".getBytes(StandardCharsets.UTF_8)));

        files.assertReadTimes(1);
    }

    @Test
    void aMissingReplayFileIsNotFoundWithItsCode() throws Exception {
        when(replayService.completedFile("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get(RESTMappingV1.PANEL_REPLAYS + "/missing/file"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("REPLAY_NOT_FOUND"));
    }

    @Test
    void aPendingReplayAnswersWithItsStatusAndNoFileUrl() throws Exception {
        when(replayService.getPanelReplay("r1")).thenReturn(Optional.of(new PanelReplayView("r1", "26.1.2", MediaStatus.PENDING, 2048L, 1000L,
            "00000000-0000-0000-0000-000000000001", "Target", List.of(), null, null)));

        mockMvc.perform(get(RESTMappingV1.PANEL_REPLAYS + "/r1").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.replayUrl").value(""));
    }

    @Test
    void labelsAreSavedInTheNameOfTheSignedInStaffMember() throws Exception {
        when(replayService.submitLabels(eq(server), eq(STAFF_EMAIL), eq("r1"), any())).thenReturn(true);

        mockMvc.perform(labelling("r1")).andExpect(status().isOk());

        verify(replayService).submitLabels(eq(server), eq(STAFF_EMAIL), eq("r1"), argThat(labels -> labels.size() == 1
            && labels.getFirst().getVerdict().equals("legit")));
    }

    @Test
    void labelsForAReplayThatIsNotCompleteAreNotFound() throws Exception {
        when(replayService.submitLabels(any(), any(), eq("r1"), any())).thenReturn(false);

        mockMvc.perform(labelling("r1"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("REPLAY_NOT_FOUND"));
    }

    @Test
    void anUnknownReplayIsNotFoundWithItsCode() throws Exception {
        when(replayService.getPanelReplay("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get(RESTMappingV1.PANEL_REPLAYS + "/missing").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("REPLAY_NOT_FOUND"));
    }

    private MockHttpServletRequestBuilder labelling(String replayId) {
        return post(RESTMappingV1.PANEL_REPLAYS + "/" + replayId + "/label")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"players\":[{\"uuid\":\"00000000-0000-0000-0000-000000000001\",\"verdict\":\"legit\"}]}")
            .requestAttr(RequestAttribute.SERVER, server)
            .requestAttr(RequestAttribute.SESSION, AuthSessionData.builder().email(STAFF_EMAIL).build());
    }

    private static ReplayLabel label() {
        ReplayLabel.TimeRange range = new ReplayLabel.TimeRange();
        range.setStartMs(100);
        range.setEndMs(2_500);
        ReplayLabel.CheatDetail cheat = new ReplayLabel.CheatDetail();
        cheat.setType("movement");
        cheat.setTimeRanges(List.of(range));
        ReplayLabel label = new ReplayLabel();
        label.setUuid("00000000-0000-0000-0000-000000000001");
        label.setVerdict("cheating");
        label.setCheats(List.of(cheat));
        return label;
    }
}
