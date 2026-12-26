package gg.modl.backend.voice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceShareService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PublicSharedVoiceControllerTest {
    private static final String TOKEN = "a".repeat(43);
    private static final String BASE = RESTMappingV1.PUBLIC_SHARED_VOICE_CLIPS + "/" + TOKEN;
    private static final byte[] SHARED = "shared".getBytes(StandardCharsets.UTF_8);

    private VoiceShareService shares;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        shares = mock(VoiceShareService.class);
        when(shares.open(anyString(), any())).thenReturn(Optional.empty());
        when(shares.openFile(anyString())).thenReturn(Optional.empty());
        mockMvc = MockMvcBuilders.standaloneSetup(new PublicSharedVoiceController(shares, new ClientIpResolver(), mock(ClipTranscripts.class)))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ResourceHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .build();
    }

    @Test
    void anUnknownLinkIsNotFoundWithOneCodeOnBothRoutes() throws Exception {
        for (String path : new String[] {BASE, BASE + "/file"}) {
            mockMvc.perform(get(path).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(VoiceFailures.VOICE_SHARE_NOT_FOUND));
        }
    }

    @Test
    void theFileIsServedAsAPrivateDownloadWithoutCountingAView() throws Exception {
        ObjectStorage storage = mock(ObjectStorage.class);
        String key = "modl_instance/voice/shared.modlvoice";
        when(storage.read(key)).thenAnswer(call -> new ByteArrayInputStream(SHARED));
        when(shares.openFile(TOKEN)).thenReturn(Optional.of(new StoredMediaFile(storage,
            new StoredObject(key, SHARED.length, VoiceClipService.CONTENT_TYPE, Instant.parse("2026-12-01T12:00:00Z")))));

        mockMvc.perform(get(BASE + "/file"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_OCTET_STREAM_VALUE))
            .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, SHARED.length))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store, private"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(content().bytes(SHARED));

        verify(shares, never()).open(any(), any());
    }
}
