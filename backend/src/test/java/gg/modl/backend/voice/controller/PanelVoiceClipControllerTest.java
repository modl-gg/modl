package gg.modl.backend.voice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.VoiceClipLabelService;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceClipStaffService;
import gg.modl.backend.voice.service.VoiceShareService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PanelVoiceClipControllerTest {
    private static final String FILE = RESTMappingV1.PANEL_VOICE_CLIPS + "/clip/file";
    private static final String REVISION = "a".repeat(64);
    private static final byte[] ARCHIVE = "archive".getBytes(StandardCharsets.UTF_8);

    private final Server server = TestServers.server("server", "owner@example.com");
    private VoiceClipStaffService clips;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        clips = mock(VoiceClipStaffService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PanelVoiceClipController(clips, mock(VoiceShareService.class),
                mock(VoiceClipLabelService.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ResourceHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .build();
    }

    @Test
    void theFileOfTheNamedRevisionIsServed() throws Exception {
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.read("key")).thenReturn(new ByteArrayInputStream(ARCHIVE));
        when(clips.file(eq(server), any(), eq("clip"), eq(REVISION), eq(MediaAccessKind.DOWNLOAD))).thenReturn(new StoredMediaFile(storage,
            new StoredObject("key", ARCHIVE.length, VoiceClipService.CONTENT_TYPE, Instant.parse("2026-12-01T12:00:00Z"))));

        mockMvc.perform(get(FILE).param("revision", REVISION).param("download", "true").requestAttr(RequestAttribute.SERVER, server))
            .andExpect(status().isOk())
            .andExpect(content().bytes(ARCHIVE));
    }

    @Test
    void anotherRevisionIsAConflictWithItsCode() throws Exception {
        when(clips.file(eq(server), any(), eq("clip"), eq(REVISION), eq(MediaAccessKind.PLAY))).thenThrow(VoiceFailures.clipChanged());

        mockMvc.perform(get(FILE).param("revision", REVISION).requestAttr(RequestAttribute.SERVER, server))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(VoiceFailures.VOICE_CLIP_CHANGED));
    }

    @Test
    void aRequestThatNamesNoRevisionIsRefused() throws Exception {
        mockMvc.perform(get(FILE).requestAttr(RequestAttribute.SERVER, server))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        verifyNoInteractions(clips);
    }
}
