package gg.modl.backend.storage.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.ConcurrentUpdateException;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PunishmentEvidenceService;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.player.service.PunishmentQueryService.UploadedEvidenceItem;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitExceededException;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.dto.request.EvidenceConfirmUploadRequest;
import gg.modl.backend.storage.dto.request.EvidenceItemRequest;
import gg.modl.backend.storage.dto.request.EvidencePresignUploadRequest;
import gg.modl.backend.storage.dto.request.SubmitEvidenceRequest;
import gg.modl.backend.storage.dto.response.PresignUploadResponse;
import gg.modl.backend.storage.dto.response.UploadResponse;
import gg.modl.backend.storage.repository.StorageFile;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EvidenceUploadServiceTest {
    private static final String EVIDENCE_KEY = "modl_instance/evidence/PUN-1/file.png";
    private static final String EVIDENCE_URL = "/v1/storage/objects/" + EVIDENCE_KEY;

    @Mock
    private EvidenceUploadTokenService tokenService;

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private InstanceContext instanceContext;

    @Mock
    private PunishmentEvidenceService punishmentEvidenceService;

    @Mock
    private StorageMetadataService storageMetadataService;

    @Mock
    private UploadOrchestrationService uploadOrchestrationService;

    @Mock
    private StoredObjectUrlResolver storedObjectUrlResolver;

    @Mock
    private ObjectStorage objectStorage;

    @Mock
    private UnitOfWork unitOfWork;

    private final Server server = TestServers.server("server", "admin@example.com");
    private EvidenceUploadService evidenceUploadService;

    @BeforeEach
    void setUp() {
        evidenceUploadService = new EvidenceUploadService(
            tokenService,
            new EvidenceUploadAllowance(new BucketPool()),
            playerRepository,
            instanceContext,
            new MediaValidationService(mock(StorageLimitPolicy.class)),
            punishmentEvidenceService,
            storageMetadataService,
            uploadOrchestrationService,
            storedObjectUrlResolver,
            objectStorage,
            unitOfWork
        );
        lenient().when(objectStorage.publicUrl(EVIDENCE_KEY)).thenReturn(EVIDENCE_URL);
        lenient().doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(unitOfWork).write(ArgumentMatchers.<Runnable>any());
        lenient().when(tokenService.validateToken("token-1")).thenReturn(uploadToken());
        lenient().when(tokenService.invalidateToken("token-1")).thenReturn(true);
        lenient().when(instanceContext.instance()).thenReturn(server);
    }

    @Test
    void submitEvidenceDelegatesPunishmentMutationAndInvalidatesToken() {
        when(storedObjectUrlResolver.keyOf(EVIDENCE_URL)).thenReturn(Optional.of(EVIDENCE_KEY));
        when(storageMetadataService.findConfirmedFiles(eq(server), any()))
            .thenReturn(Map.of(EVIDENCE_KEY, new StorageFile(EVIDENCE_KEY, "file.png", 42L, "image/png", "evidence", Instant.now())));
        when(punishmentEvidenceService.addUploadedEvidence(eq(server), eq("PUN-1"), eq("Moderator"), any(), any()))
            .thenReturn(new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, "ok", true, 1));

        evidenceUploadService.submitEvidence(
            "token-1",
            new SubmitEvidenceRequest(List.of(new EvidenceItemRequest(EVIDENCE_URL, "file.png", "image/png", 42L)))
        );

        verify(punishmentEvidenceService).addUploadedEvidence(eq(server), eq("PUN-1"), eq("Moderator"), any(), any());
        verify(tokenService).invalidateToken("token-1");
    }

    @Test
    void aSubmissionThatLosesTheTokenRaisesAConflictSoItsUnitRollsBack() {
        when(storedObjectUrlResolver.keyOf(EVIDENCE_URL)).thenReturn(Optional.of(EVIDENCE_KEY));
        when(storageMetadataService.findConfirmedFiles(eq(server), any()))
            .thenReturn(Map.of(EVIDENCE_KEY, new StorageFile(EVIDENCE_KEY, "file.png", 42L, "image/png", "evidence", Instant.now())));
        when(punishmentEvidenceService.addUploadedEvidence(eq(server), eq("PUN-1"), eq("Moderator"), any(), any()))
            .thenReturn(new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, "ok", true, 1));
        when(tokenService.invalidateToken("token-1")).thenReturn(false);
        SubmitEvidenceRequest submission =
            new SubmitEvidenceRequest(List.of(new EvidenceItemRequest(EVIDENCE_URL, "file.png", "image/png", 42L)));

        assertThrows(ConcurrentUpdateException.class, () -> evidenceUploadService.submitEvidence("token-1", submission));
    }

    @Test
    void anAbsoluteSameOriginUrlIsStoredAsTheCanonicalStorageUrl() {
        String absoluteUrl = "https://panel.example.com" + EVIDENCE_URL + "?x=1#preview";
        when(storedObjectUrlResolver.keyOf(absoluteUrl)).thenReturn(Optional.of(EVIDENCE_KEY));
        when(storageMetadataService.findConfirmedFiles(eq(server), any()))
            .thenReturn(Map.of(EVIDENCE_KEY, new StorageFile(EVIDENCE_KEY, "file.png", 42L, "image/png", "evidence", Instant.now())));
        when(punishmentEvidenceService.addUploadedEvidence(eq(server), eq("PUN-1"), eq("Moderator"), any(), any()))
            .thenReturn(new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, "ok", true, 1));

        evidenceUploadService.submitEvidence(
            "token-1",
            new SubmitEvidenceRequest(List.of(new EvidenceItemRequest(absoluteUrl, "file.png", "image/png", 42L)))
        );

        verify(punishmentEvidenceService).addUploadedEvidence(eq(server), eq("PUN-1"), eq("Moderator"), any(),
            eq(List.of(new UploadedEvidenceItem(EVIDENCE_URL, "file.png", "image/png", 42L))));
    }

    @Test
    void submitEvidenceRejectsUrlsOutsideThePunishmentScope() {
        String foreignUrl = "/v1/storage/objects/modl_instance/evidence/OTHER/file.png";
        when(storedObjectUrlResolver.keyOf(foreignUrl)).thenReturn(Optional.of("modl_instance/evidence/OTHER/file.png"));

        SubmitEvidenceRequest submission =
            new SubmitEvidenceRequest(List.of(new EvidenceItemRequest(foreignUrl, "file.png", "image/png", 42L)));

        ValidationException refused = assertThrows(ValidationException.class,
            () -> evidenceUploadService.submitEvidence("token-1", submission));

        assertEquals(EvidenceUploadService.URL_INVALID_CODE, refused.getMachineCode());
        verify(tokenService, never()).invalidateToken(any());
    }

    @Test
    void confirmUploadReturnsTheDetailsFromOrchestration() {
        UploadResponse details = new UploadResponse(EVIDENCE_KEY, EVIDENCE_URL, "file.png", 42L, "image/png");
        when(uploadOrchestrationService.confirm(server, EVIDENCE_KEY)).thenReturn(details);

        assertEquals(details, evidenceUploadService.confirmUpload("token-1", new EvidenceConfirmUploadRequest(EVIDENCE_KEY)));
    }

    @Test
    void confirmUploadRejectsKeyOutsidePunishmentScopeWithoutOrchestrating() {
        assertKeyMismatch("modl_instance/evidence/OTHER-PUN/file.png");
        verify(uploadOrchestrationService, never()).confirm(any(), any());
    }

    @Test
    void presignUploadPassesAFullStorageOn() {
        when(uploadOrchestrationService.presign(eq(server), any()))
            .thenThrow(new StorageLimitExceededException("The storage limit of 1 GB has been reached"));
        EvidencePresignUploadRequest request = new EvidencePresignUploadRequest("file.png", "image/png", 42L);

        assertThrows(StorageLimitExceededException.class, () -> evidenceUploadService.presignUpload("token-1", request));
    }

    @Test
    void oneTokenGrantsAtMostItsUploadAllowance() {
        when(uploadOrchestrationService.presign(eq(server), any())).thenReturn(presigned());
        EvidencePresignUploadRequest request = new EvidencePresignUploadRequest("file.png", "image/png", 42L);
        for (int i = 0; i < EvidenceUploadAllowance.UPLOADS_PER_TOKEN; i++) {
            evidenceUploadService.presignUpload("token-1", request);
        }

        TooManyRequestsException refused = assertThrows(TooManyRequestsException.class,
            () -> evidenceUploadService.presignUpload("token-1", request));

        assertEquals(EvidenceUploadAllowance.LIMIT_CODE, refused.getMachineCode());
        verify(uploadOrchestrationService, times(EvidenceUploadAllowance.UPLOADS_PER_TOKEN)).presign(eq(server), any());
    }

    @Test
    void aRefusedPresignDoesNotSpendTheTokenAllowance() {
        when(uploadOrchestrationService.presign(eq(server), any()))
            .thenThrow(new StorageLimitExceededException("The storage limit of 1 GB has been reached"))
            .thenReturn(presigned());
        EvidencePresignUploadRequest request = new EvidencePresignUploadRequest("file.png", "image/png", 42L);
        assertThrows(StorageLimitExceededException.class, () -> evidenceUploadService.presignUpload("token-1", request));

        for (int i = 0; i < EvidenceUploadAllowance.UPLOADS_PER_TOKEN; i++) {
            evidenceUploadService.presignUpload("token-1", request);
        }

        verify(uploadOrchestrationService, times(EvidenceUploadAllowance.UPLOADS_PER_TOKEN + 1)).presign(eq(server), any());
    }

    @Test
    void eachTokenHasItsOwnUploadAllowance() {
        when(tokenService.validateToken("token-2")).thenReturn(
            new EvidenceUploadTokenService.UploadToken("token-2", "PUN-1", "player-1", "Moderator", Instant.now()));
        when(uploadOrchestrationService.presign(eq(server), any())).thenReturn(presigned());
        EvidencePresignUploadRequest request = new EvidencePresignUploadRequest("file.png", "image/png", 42L);
        for (int i = 0; i < EvidenceUploadAllowance.UPLOADS_PER_TOKEN; i++) {
            evidenceUploadService.presignUpload("token-1", request);
        }

        assertEquals(EVIDENCE_KEY, evidenceUploadService.presignUpload("token-2", request).key());
    }

    @Test
    void anInvalidTokenIsNotFound() {
        when(tokenService.validateToken("expired")).thenReturn(null);
        EvidencePresignUploadRequest request = new EvidencePresignUploadRequest("file.png", "image/png", 42L);

        ResourceNotFoundException refused = assertThrows(ResourceNotFoundException.class,
            () -> evidenceUploadService.presignUpload("expired", request));

        assertEquals(EvidenceUploadService.TOKEN_INVALID_CODE, refused.getMachineCode());
        verify(uploadOrchestrationService, never()).presign(any(), any());
    }

    @Test
    void keysOutsideTheStorageNamespaceAreRejected() {
        assertKeyMismatch("other/evidence/PUN-1/file.png");
    }

    private void assertKeyMismatch(String key) {
        EvidenceConfirmUploadRequest request = new EvidenceConfirmUploadRequest(key);

        ForbiddenException refused = assertThrows(ForbiddenException.class,
            () -> evidenceUploadService.confirmUpload("token-1", request));

        assertEquals(EvidenceUploadService.KEY_MISMATCH_CODE, refused.getMachineCode());
    }

    private static PresignUploadResponse presigned() {
        return new PresignUploadResponse("/upload", EVIDENCE_KEY, Instant.now(), "PUT", Map.of());
    }

    private static EvidenceUploadTokenService.UploadToken uploadToken() {
        return new EvidenceUploadTokenService.UploadToken("token-1", "PUN-1", "player-1", "Moderator", Instant.now());
    }
}
