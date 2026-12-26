package gg.modl.backend.voice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.backend.voice.service.VoiceDataService;
import gg.modl.backend.voice.service.VoiceExemptionService;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PanelVoiceDataControllerTest {
    private static final String TOKEN = "export-token";
    private static final byte[] ARCHIVE = "archive".getBytes(StandardCharsets.UTF_8);

    private VoiceDataService voiceData;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        voiceData = mock(VoiceDataService.class);
        when(voiceData.exportedPlayer(anyString())).thenReturn(Optional.empty());
        when(voiceData.exportedPlayer(TOKEN)).thenReturn(Optional.of(VoiceTestClips.TARGET));
        mockMvc = MockMvcBuilders.standaloneSetup(new PanelVoiceDataController(voiceData, mock(VoiceExemptionService.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new JacksonJsonHttpMessageConverter())
            .build();
    }

    @Test
    void theArchiveIsWrittenWhileTheRequestRunsSoNoAsyncTimeoutCutsItOff() throws Exception {
        doAnswer(call -> {
            call.<OutputStream>getArgument(1).write(ARCHIVE);
            return null;
        }).when(voiceData).writeArchive(eq(VoiceTestClips.TARGET), any());

        mockMvc.perform(get(archiveOf(VoiceTestClips.TARGET, TOKEN)))
            .andExpect(request().asyncNotStarted())
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/zip"))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store, private"))
            .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"voice-data-" + VoiceTestClips.TARGET + ".zip\""))
            .andExpect(content().bytes(ARCHIVE));
    }

    @Test
    void anUnknownTokenAndAnotherPlayersTokenAreNotFoundAndNothingIsWritten() throws Exception {
        for (String path : new String[] {archiveOf(VoiceTestClips.TARGET, "unknown"), archiveOf(VoiceTestClips.REPORTER, TOKEN)}) {
            mockMvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andExpect(jsonPath("$.code").value(VoiceFailures.VOICE_EXPORT_NOT_FOUND));
        }

        verify(voiceData, never()).writeArchive(any(), any());
    }

    private static String archiveOf(String playerUuid, String token) {
        return RESTMappingV1.PANEL_PLAYERS + "/" + playerUuid + "/voice-data/export/" + token;
    }
}
