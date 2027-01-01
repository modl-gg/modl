package gg.modl.backend.storage.service;

import org.mockito.ArgumentCaptor;
import gg.modl.backend.storage.PublicUpload;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.TemporaryUploadLimitExceededException;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.storage.backend.SwitchableStorageFixtures;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.support.TestServers;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UploadOrchestrationServiceTest {
    private static final String KEY = "modl_instance/evidence/PUN-1/file.png";
    private static final String STAFF = "staff@example.com";
    private static final Instant EXPIRES_AT = Instant.parse("2030-01-01T00:00:00Z");

    @Mock
    private MediaValidationService validationService;

    @Mock
    private ObjectStorage objectStorage;

    @Mock
    private StorageMetadataService storageMetadataService;

    @Mock
    private StorageLimitPolicy storageLimitPolicy;

    private final Server server = TestServers.server("server", "admin@example.com");
    private UploadOrchestrationService uploadOrchestrationService;

    @BeforeEach
    void setUp() {
        uploadOrchestrationService = new UploadOrchestrationService(
            validationService, objectStorage, storageMetadataService, storageLimitPolicy);
        lenient().when(storageLimitPolicy.uploadDeadline()).thenReturn(EXPIRES_AT);
    }

    @Test
    void presignReservesTheDeclaredSizeAndReturnsTheStorageUploadTarget() {
        allowMetadata("evidence");
        stubPresign();

        PresignUploadResponse upload = uploadOrchestrationService.presign(request());

        assertEquals("/v1/storage/objects/x?sig=1", upload.presignedUrl());
        assertEquals("PUT", upload.method());
        assertEquals(EXPIRES_AT, upload.expiresAt());
        assertTrue(upload.key().startsWith("modl_instance/evidence/PUN-1/"));
        verify(storageLimitPolicy).reserveForStaff(upload.key(), 42L, EXPIRES_AT, STAFF);
    }

    @Test
    void presignRejectsWhenMetadataValidationFails() {
        when(validationService.rejectionOf("file.png", "image/png", 42L, "evidence", false))
            .thenReturn(Optional.of("File type not allowed"));

        ValidationException refused = assertThrows(ValidationException.class,
            () -> uploadOrchestrationService.presign(request()));

        assertEquals(UploadOrchestrationService.UPLOAD_INVALID_CODE, refused.getMachineCode());
        verify(objectStorage, never()).presignUpload(anyString(), anyString(), anyLong());
    }

    @Test
    void presignReportsAFullStorageWithoutReturningATarget() {
        allowMetadata("evidence");
        doThrow(new StorageLimitExceededException("full")).when(storageLimitPolicy).reserveForStaff(anyString(), eq(42L), eq(EXPIRES_AT), eq(STAFF));

        StorageLimitExceededException refused = assertThrows(StorageLimitExceededException.class,
            () -> uploadOrchestrationService.presign(request()));

        assertEquals("full", refused.getMessage());
        assertEquals(StorageLimitExceededException.CODE, refused.getMachineCode());
        verify(objectStorage, never()).presignUpload(anyString(), anyString(), anyLong());
    }

    @Test
    void aPresignThatFailsReleasesItsReservation() {
        allowMetadata("evidence");
        when(objectStorage.presignUpload(anyString(), anyString(), anyLong())).thenThrow(new IllegalStateException("signer down"));

        assertThrows(IllegalStateException.class, () -> uploadOrchestrationService.presign(request()));

        ArgumentCaptor<String> reserved = ArgumentCaptor.forClass(String.class);
        verify(storageLimitPolicy).reserveForStaff(reserved.capture(), eq(42L), eq(EXPIRES_AT), eq(STAFF));
        verify(storageLimitPolicy).cancel(reserved.getValue());
    }

    @Test
    void everyPublicPresignUsesThePublicBudgetOfItsRecordAndClient() {
        when(validationService.rejectionOf("file.png", "image/png", 42L, "ticket", true)).thenReturn(Optional.empty());
        doThrow(new TemporaryUploadLimitExceededException()).when(storageLimitPolicy)
            .reservePublic(anyString(), eq(42L), eq(EXPIRES_AT), any(PublicUpload.class));

        TemporaryUploadLimitExceededException refused = assertThrows(TemporaryUploadLimitExceededException.class,
            () -> uploadOrchestrationService.presign(
                new UploadOrchestrationService.UploadPresignRequest("ticket", "file.png", "image/png", 42L, "SUPPORT-1", new Uploader.Visitor("203.0.113.7"))));

        assertEquals(TemporaryUploadLimitExceededException.CODE, refused.getMachineCode());
        verify(objectStorage, never()).presignUpload(anyString(), anyString(), anyLong());
        verify(storageLimitPolicy, never()).reserveForStaff(anyString(), anyLong(), any(), anyString());
        ArgumentCaptor<PublicUpload> upload = ArgumentCaptor.forClass(PublicUpload.class);
        verify(storageLimitPolicy).reservePublic(anyString(), eq(42L), eq(EXPIRES_AT), upload.capture());
        assertEquals("203.0.113.7", upload.getValue().clientNetwork());
        assertEquals("modl_instance/tickets/SUPPORT-1/", upload.getValue().recordPrefix());
    }

    @Test
    void anAnonymousFileOverTheBudgetOfItsNetworkIsInvalidAndReservesNothing() {
        when(storageLimitPolicy.maxPublicUploadBytes(MediaCategory.TICKET)).thenReturn(64L * 1024 * 1024);
        UploadOrchestrationService service = new UploadOrchestrationService(new MediaValidationService(storageLimitPolicy),
            objectStorage, storageMetadataService, storageLimitPolicy);
        UploadOrchestrationService.UploadPresignRequest request = new UploadOrchestrationService.UploadPresignRequest(
            "ticket", "clip.png", "image/png", 65L * 1024 * 1024, "SUPPORT-1", new Uploader.Visitor("203.0.113.7"));

        ValidationException refused = assertThrows(ValidationException.class, () -> service.presign(request));

        assertEquals(UploadOrchestrationService.UPLOAD_INVALID_CODE, refused.getMachineCode());
        assertEquals("File exceeds maximum size of 64 MB", refused.getMessage());
        verify(storageLimitPolicy, never()).reservePublic(anyString(), anyLong(), any(), any());
    }

    @Test
    void confirmRecordsTheStoredObjectAndReturnsItsPublicUrl() {
        when(objectStorage.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, 42L, "image/png", Instant.now())));
        when(storageMetadataService.confirmUpload(server, KEY, 42L, "image/png")).thenReturn(UploadConfirmation.RECORDED);
        when(objectStorage.publicUrl(KEY)).thenReturn("/v1/storage/objects/" + KEY);

        UploadResponse upload = uploadOrchestrationService.confirm(server, KEY);

        assertEquals("/v1/storage/objects/" + KEY, upload.url());
        assertEquals(42L, upload.size());
        assertEquals("file.png", upload.fileName());
    }

    @Test
    void confirmLinksAnObjectInABucketThroughTheStorageRoute() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, 42L, "image/png", Instant.now())));
        when(storageMetadataService.confirmUpload(server, KEY, 42L, "image/png")).thenReturn(UploadConfirmation.RECORDED);
        UploadOrchestrationService service = new UploadOrchestrationService(validationService,
            SwitchableStorageFixtures.stable(StorageType.S3, bucket), storageMetadataService, storageLimitPolicy);

        assertEquals(StoredObjectRoute.of(KEY), service.confirm(server, KEY).url());
    }

    @Test
    void confirmReturnsUploadNotFoundWhenObjectMissing() {
        when(objectStorage.stat(KEY)).thenReturn(Optional.empty());

        assertUploadNotFound(() -> uploadOrchestrationService.confirm(server, KEY));
        verify(storageMetadataService, never()).confirmUpload(any(), anyString(), anyLong(), anyString());
    }

    @Test
    void anExpiredOrUnmatchedConfirmationLeavesTheObjectToReclamation() {
        when(objectStorage.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, 42L, "image/png", Instant.now())));
        when(storageMetadataService.confirmUpload(server, KEY, 42L, "image/png")).thenReturn(UploadConfirmation.EXPIRED);

        assertUploadNotFound(() -> uploadOrchestrationService.confirm(server, KEY));
        verify(objectStorage, never()).delete(anyString());
        verify(objectStorage, never()).deleteAll(anyCollection());
    }

    @Test
    void confirmingAnotherCaseOfARecordedKeyFindsNothingAndDeletesNothing(@TempDir Path root) {
        LocalObjectStorage localStorage = new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
        String recorded = "modl_instance/tickets/new/Shot.PNG";
        localStorage.write(recorded, new ByteArrayInputStream(new byte[] {1}), 1, "image/png");
        UploadOrchestrationService service =
            new UploadOrchestrationService(validationService, localStorage, storageMetadataService, storageLimitPolicy);

        assertUploadNotFound(() -> service.confirm(server, "modl_instance/tickets/new/shot.png"));
        assertTrue(localStorage.exists(recorded));
        verify(storageMetadataService, never()).confirmUpload(any(), anyString(), anyLong(), anyString());
    }

    private static void assertUploadNotFound(Executable confirmation) {
        ResourceNotFoundException refused = assertThrows(ResourceNotFoundException.class, confirmation);
        assertEquals(UploadOrchestrationService.UPLOAD_NOT_FOUND_CODE, refused.getMachineCode());
    }

    private void allowMetadata(String uploadType) {
        when(validationService.rejectionOf("file.png", "image/png", 42L, uploadType, false))
            .thenReturn(Optional.empty());
    }

    private void stubPresign() {
        when(objectStorage.presignUpload(anyString(), eq("image/png"), eq(42L)))
            .thenReturn(new UploadTarget("/v1/storage/objects/x?sig=1", "PUT", Map.of("Content-Type", "image/png"), EXPIRES_AT));
    }

    private static UploadOrchestrationService.UploadPresignRequest request() {
        return new UploadOrchestrationService.UploadPresignRequest("evidence", "file.png", "image/png", 42L, "PUN-1", new Uploader.Staff(STAFF));
    }
}
