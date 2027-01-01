package gg.modl.backend.storage.service;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PanelMediaUploadServiceTest {

    private static final Server SERVER = TestServers.server("server", "admin@example.com");
    private static final String STAFF_EMAIL = "staff@example.com";
    private static final String KEY = StorageNamespace.KEY_PREFIX + "tickets/t1/upload.png";
    private static final UploadOrchestrationService.UploadPresignRequest PRESIGN_REQUEST =
        new UploadOrchestrationService.UploadPresignRequest("ticket", "upload.png", "image/png", 1024, "t1", new Uploader.Staff(STAFF_EMAIL));

    private final PanelMediaUploadAuthorizer uploadAuthorizer = mock(PanelMediaUploadAuthorizer.class);
    private final UploadOrchestrationService uploadOrchestrationService = mock(UploadOrchestrationService.class);
    private final PanelMediaUploadService service = new PanelMediaUploadService(uploadAuthorizer, uploadOrchestrationService);

    @Test
    void presignIsAuthorizedForTheRequestedUploadTypeBeforeStorageIsReserved() {
        PresignUploadResponse outcome = new PresignUploadResponse("/v1/storage/objects/x", KEY, Instant.EPOCH, "PUT", Map.of());
        when(uploadOrchestrationService.presign(PRESIGN_REQUEST)).thenReturn(outcome);

        assertSame(outcome, service.presign(SERVER, STAFF_EMAIL, PRESIGN_REQUEST));

        verify(uploadAuthorizer).authorizePresign(SERVER, STAFF_EMAIL, "ticket");
    }

    @Test
    void deniedPresignNeverReachesStorage() {
        doThrow(new ForbiddenException("denied")).when(uploadAuthorizer).authorizePresign(SERVER, STAFF_EMAIL, "ticket");

        assertThrows(ForbiddenException.class, () -> service.presign(SERVER, STAFF_EMAIL, PRESIGN_REQUEST));

        verifyNoInteractions(uploadOrchestrationService);
    }

    @Test
    void confirmIsAuthorizedForTheStoredKey() {
        UploadResponse outcome = new UploadResponse(KEY, "/v1/storage/objects/" + KEY, "upload.png", 1024L, "image/png");
        when(uploadOrchestrationService.confirm(SERVER, KEY)).thenReturn(outcome);

        assertSame(outcome, service.confirm(SERVER, STAFF_EMAIL, KEY));

        verify(uploadAuthorizer).authorizeConfirm(SERVER, STAFF_EMAIL, KEY);
    }

    @Test
    void deniedConfirmNeverRecordsTheUpload() {
        doThrow(new ForbiddenException("denied")).when(uploadAuthorizer).authorizeConfirm(SERVER, STAFF_EMAIL, KEY);

        assertThrows(ForbiddenException.class, () -> service.confirm(SERVER, STAFF_EMAIL, KEY));

        verify(uploadOrchestrationService, never()).confirm(any(Server.class), anyString());
    }
}
