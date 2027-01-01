package gg.modl.backend.storage.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.RecordUploadLimitExceededException;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.TemporaryUploadLimitExceededException;
import gg.modl.backend.storage.UploadFormat;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.service.MediaAccessService;
import gg.modl.backend.storage.service.MediaValidationService;
import gg.modl.backend.storage.service.UploadOrchestrationService;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PublicMediaControllerTest {
    private static final String TICKET_PRESIGN_BODY = "{\"uploadType\":\"ticket\",\"fileName\":\"shot.png\","
        + "\"contentType\":\"image/png\",\"fileSize\":1024,\"entityId\":\"T-1\",\"accessToken\":\"token\"}";

    private UploadOrchestrationService uploads;
    private MediaAccessService access;
    private MediaValidationService validation;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        uploads = mock(UploadOrchestrationService.class);
        ClientIpResolver clientIpResolver = mock(ClientIpResolver.class);
        when(clientIpResolver.resolveNetwork(any())).thenReturn("203.0.113.0");
        server = TestServers.server("Demo", "admin@example.com");
        access = mock(MediaAccessService.class);
        when(access.publicUploadCategory(eq(server), any(), any(), any())).thenReturn(MediaCategory.TICKET);
        validation = mock(MediaValidationService.class);
        PublicMediaController controller = new PublicMediaController(mock(ObjectStorage.class),
            validation, access, uploads, clientIpResolver);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ProtoBinaryHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .defaultRequest(post("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void theConfigNamesTheTypesAndTheLimitsOfAnonymousFiles() throws Exception {
        when(validation.supportedFormats()).thenReturn(Map.of("tickets", List.of(UploadFormat.JPEG, UploadFormat.MP4)));
        when(validation.publicSizeLimits()).thenReturn(Map.of("tickets", 64L * 1024 * 1024));

        mockMvc.perform(get(RESTMappingV1.PUBLIC_MEDIA + "/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.supportedTypes.tickets.types[0]").value("image/jpeg"))
            .andExpect(jsonPath("$.supportedTypes.tickets.types[1]").value("video/mp4"))
            .andExpect(jsonPath("$.supportedTypes.tickets.endings.jpg").value("image/jpeg"))
            .andExpect(jsonPath("$.supportedTypes.tickets.endings.mp4").value("video/mp4"))
            .andExpect(jsonPath("$.fileSizeLimits.tickets").value(String.valueOf(64L * 1024 * 1024)));
    }

    @Test
    void aFullRecordAnswersWithItsOwnCodeAndMessage() throws Exception {
        when(uploads.presign(any())).thenThrow(new RecordUploadLimitExceededException());

        expectError(presign(TICKET_PRESIGN_BODY), 400, RecordUploadLimitExceededException.CODE)
            .andExpect(jsonPath("$.message").value("This ticket or appeal cannot take more files."));
    }

    @Test
    void theTemporaryLimitAnswersWithItsOwnCodeAndMessage() throws Exception {
        TemporaryUploadLimitExceededException limit = new TemporaryUploadLimitExceededException();
        when(uploads.presign(any())).thenThrow(limit);

        expectError(presign(TICKET_PRESIGN_BODY), 400, TemporaryUploadLimitExceededException.CODE)
            .andExpect(jsonPath("$.message").value(limit.getMessage()));
    }

    @Test
    void fullStorageAnswersStorageFull() throws Exception {
        when(uploads.presign(any())).thenThrow(new StorageLimitExceededException("Storage is full"));

        expectError(presign(TICKET_PRESIGN_BODY), 507, StorageLimitExceededException.CODE)
            .andExpect(jsonPath("$.message").value("Storage is full"));
    }

    @Test
    void aPresignStoresTheUploadUnderTheCategoryOfTheRecord() throws Exception {
        when(access.publicUploadCategory(server, MediaCategory.TICKET, "T-1", "token")).thenReturn(MediaCategory.APPEAL);
        when(uploads.presign(any())).thenReturn(
            new PresignUploadResponse("/upload", "modl_instance/appeal/T-1/shot.png", Instant.EPOCH, "PUT", Map.of()));

        presign(TICKET_PRESIGN_BODY).andExpect(status().isOk());

        ArgumentCaptor<UploadOrchestrationService.UploadPresignRequest> request =
            ArgumentCaptor.forClass(UploadOrchestrationService.UploadPresignRequest.class);
        verify(uploads).presign(request.capture());
        assertThat(request.getValue().uploadType()).isEqualTo(MediaCategory.APPEAL.uploadType());
    }

    @Test
    void aTypeThatIsNotPublicIsRefusedWithItsCode() throws Exception {
        expectError(presign("{\"uploadType\":\"evidence\",\"fileName\":\"shot.png\","
                + "\"contentType\":\"image/png\",\"fileSize\":1024}"),
            400, PublicMediaController.TYPE_NOT_ALLOWED_CODE);
    }

    @Test
    void anUploadInThePluralAppealFolderIsConfirmedAsAnAppeal() throws Exception {
        String key = "modl_instance/appeals/A-1/shot.png";
        when(validation.extractEntityId(key)).thenReturn("A-1");
        when(uploads.confirm(server, key)).thenReturn(new UploadResponse(key, "/v1/storage/objects/" + key, "shot.png", 1L, "image/png"));

        confirm(key).andExpect(status().isOk());

        verify(access).requirePublicConfirmAccess(server, MediaCategory.APPEAL, "A-1", "token");
    }

    @Test
    void anUploadOutsideTheTicketAndAppealFoldersIsNeverConfirmedPublicly() throws Exception {
        expectError(confirm("modl_instance/evidence/tickets/shot.png"), 403, PublicMediaController.TYPE_NOT_ALLOWED_CODE);
    }

    private ResultActions confirm(String key) throws Exception {
        return mockMvc.perform(post(RESTMappingV1.PUBLIC_MEDIA + "/confirm")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"key\":\"" + key + "\",\"accessToken\":\"token\"}"));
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
