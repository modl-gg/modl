package gg.modl.backend.storage.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.TemporaryUploadLimitExceededException;
import gg.modl.backend.storage.service.MediaAccessService;
import gg.modl.backend.storage.service.MediaValidationService;
import gg.modl.backend.storage.service.UploadOrchestrationService;
import gg.modl.backend.support.TestServers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PublicMediaControllerTest {
    private static final String TICKET_PRESIGN_BODY = "{\"uploadType\":\"ticket\",\"fileName\":\"shot.png\","
        + "\"contentType\":\"image/png\",\"fileSize\":1024,\"entityId\":\"T-1\",\"accessToken\":\"token\"}";

    private UploadOrchestrationService uploads;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        uploads = mock(UploadOrchestrationService.class);
        ClientIpResolver clientIpResolver = mock(ClientIpResolver.class);
        when(clientIpResolver.resolveNetwork(any())).thenReturn("203.0.113.0");
        server = TestServers.server("Demo", "admin@example.com");
        PublicMediaController controller = new PublicMediaController(mock(ObjectStorage.class),
            mock(MediaValidationService.class), mock(MediaAccessService.class), uploads, clientIpResolver);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ProtoBinaryHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .defaultRequest(post("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void theTemporaryLimitAnswersWithItsOwnCodeAndMessage() throws Exception {
        TemporaryUploadLimitExceededException limit = new TemporaryUploadLimitExceededException();
        when(uploads.presign(eq(server), any())).thenThrow(limit);

        expectError(presign(TICKET_PRESIGN_BODY), 400, TemporaryUploadLimitExceededException.CODE)
            .andExpect(jsonPath("$.message").value(limit.getMessage()));
    }

    @Test
    void fullStorageAnswersStorageFull() throws Exception {
        when(uploads.presign(eq(server), any())).thenThrow(new StorageLimitExceededException("Storage is full"));

        expectError(presign(TICKET_PRESIGN_BODY), 507, StorageLimitExceededException.CODE)
            .andExpect(jsonPath("$.message").value("Storage is full"));
    }

    @Test
    void aTypeThatIsNotPublicIsRefusedWithItsCode() throws Exception {
        expectError(presign("{\"uploadType\":\"evidence\",\"fileName\":\"shot.png\","
                + "\"contentType\":\"image/png\",\"fileSize\":1024}"),
            400, PublicMediaController.TYPE_NOT_ALLOWED_CODE);
    }

    private ResultActions presign(String body) throws Exception {
        return mockMvc.perform(post(RESTMappingV1.PUBLIC_MEDIA + "/presign")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private static ResultActions expectError(ResultActions result, int httpStatus, String code) throws Exception {
        return result.andExpect(status().is(httpStatus))
            .andExpect(jsonPath("$.status").value(httpStatus))
            .andExpect(jsonPath("$.message").isNotEmpty())
            .andExpect(jsonPath("$.code").value(code));
    }
}
