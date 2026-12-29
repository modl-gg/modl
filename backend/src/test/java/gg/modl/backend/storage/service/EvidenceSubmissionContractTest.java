package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.EvidenceFileAttachments;
import gg.modl.backend.punishment.service.PunishmentChangePushes;
import gg.modl.backend.punishment.service.PunishmentEvidenceService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageContractFixture;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.dto.request.EvidenceItemRequest;
import gg.modl.backend.storage.dto.request.SubmitEvidenceRequest;
import gg.modl.backend.storage.repository.JooqEvidenceUploadTokenRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class EvidenceSubmissionContractTest {
    private static final String PUNISHMENT = "PUN12345";
    private static final String KEY = "modl_instance/evidence/" + PUNISHMENT + "/file.png";
    private static final String URL = "/v1/storage/objects/" + KEY;
    private static final String PLAYER = "11111111-2222-3333-4444-555555555555";
    private static final String SUBMITTED = "submitted";
    private static final SubmitEvidenceRequest SUBMISSION =
        new SubmitEvidenceRequest(List.of(new EvidenceItemRequest(URL, "file.png")));

    @TempDir
    Path directory;

    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private EvidenceUploadTokenService tokens;

    @SqlContractTest
    void aSubmissionAttachesTheFileAndInvalidatesTheToken(DialectTarget target) {
        try (StorageContractFixture storage = start(target, new RetryInjection())) {
            EvidenceUploadService service = service(storage);
            String token = tokens.createToken(storage.server(), PUNISHMENT, PLAYER, "Moderator", null);
            givenThePunishmentExists();

            service.submitEvidence(token, SUBMISSION);

            assertThat(storage.unattachedExpiryOf(KEY)).isNull();
            assertThat(tokens.validateToken(token)).isNull();
            verify(punishments, atLeastOnce()).appendEvidence(eq(PUNISHMENT), argThat(evidence -> evidence.size() == 1
                && URL.equals(evidence.getFirst().url())), any());
        }
    }

    @SqlContractTest
    void evidenceOfAStaffLinkCarriesTheirIdAndEvidenceOfAConsoleLinkItsName(DialectTarget target) {
        try (StorageContractFixture storage = start(target, WriteAttemptHook.NONE)) {
            EvidenceUploadService service = service(storage);
            givenThePunishmentExists();

            service.submitEvidence(tokens.createToken(storage.server(), PUNISHMENT, PLAYER, null, "staff-1"), SUBMISSION);
            service.submitEvidence(tokens.createToken(storage.server(), PUNISHMENT, PLAYER, "Console", null), SUBMISSION);

            ArgumentCaptor<List<PunishmentEvidence>> evidence = ArgumentCaptor.captor();
            ArgumentCaptor<PunishmentNote> notes = ArgumentCaptor.captor();
            verify(punishments, times(2)).appendEvidence(eq(PUNISHMENT), evidence.capture(), notes.capture());
            assertThat(evidence.getAllValues()).extracting(items -> items.getFirst().uploadedById())
                .containsExactly("staff-1", null);
            assertThat(evidence.getAllValues()).extracting(items -> items.getFirst().uploadedBy())
                .containsExactly(null, "Console");
            assertThat(notes.getAllValues()).extracting(PunishmentNote::issuerId).containsExactly("staff-1", null);
            assertThat(notes.getAllValues()).extracting(PunishmentNote::issuerName).containsExactly(null, "Console");
        }
    }

    @SqlContractTest
    void aMissingPunishmentLeavesTheFileUnattachedAndTheTokenValid(DialectTarget target) {
        try (StorageContractFixture storage = start(target, WriteAttemptHook.NONE)) {
            EvidenceUploadService service = service(storage);
            String token = tokens.createToken(storage.server(), PUNISHMENT, PLAYER, "Moderator", null);

            assertThatThrownBy(() -> service.submitEvidence(token, SUBMISSION)).isInstanceOf(ResourceNotFoundException.class);

            assertThat(storage.unattachedExpiryOf(KEY)).isNotNull();
            assertThat(tokens.validateToken(token)).isNotNull();
        }
    }

    @SqlContractTest
    void aFileRemovedDuringTheSubmissionRollsTheWholeSubmissionBackWithoutRetrying(DialectTarget target) {
        try (StorageContractFixture storage = start(target, WriteAttemptHook.NONE)) {
            EvidenceUploadService service = service(storage);
            String token = tokens.createToken(storage.server(), PUNISHMENT, PLAYER, "Moderator", null);
            givenThePunishmentExists();
            doAnswer(invocation -> {
                storage.files().deleteByKeys(List.of(KEY));
                return null;
            }).when(punishments).appendEvidence(eq(PUNISHMENT), any(), any());

            assertThatThrownBy(() -> service.submitEvidence(token, SUBMISSION))
                .isInstanceOfSatisfying(ConflictException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(EvidenceFileAttachments.UPLOAD_MISSING));
            verify(punishments).appendEvidence(eq(PUNISHMENT), any(), any());

            assertThat(storage.hasFile(KEY)).isTrue();
            assertThat(tokens.validateToken(token)).isNotNull();
        }
    }

    @SqlContractTest
    void ofTwoConcurrentSubmissionsExactlyOneSucceeds(DialectTarget target) throws Exception {
        try (StorageContractFixture storage = start(target, WriteAttemptHook.NONE);
             ExecutorService submitters = Executors.newFixedThreadPool(2)) {
            EvidenceUploadService service = service(storage);
            String token = tokens.createToken(storage.server(), PUNISHMENT, PLAYER, "Moderator", null);
            givenThePunishmentExists();
            Callable<String> submit = () -> {
                try {
                    service.submitEvidence(token, SUBMISSION);
                    return SUBMITTED;
                } catch (ResourceNotFoundException refused) {
                    return refused.getMachineCode();
                }
            };

            List<String> results = new ArrayList<>();
            for (Future<String> result : submitters.invokeAll(List.of(submit, submit))) {
                results.add(result.get());
            }

            assertThat(results).containsExactlyInAnyOrder(SUBMITTED, EvidenceUploadService.TOKEN_INVALID_CODE);
        }
    }

    private StorageContractFixture start(DialectTarget target, WriteAttemptHook attemptHook) {
        StorageContractFixture storage = StorageContractFixture.start(target, directory, attemptHook);
        storage.file(KEY, 42, StorageContractFixture.START,
            StorageContractFixture.START.plus(StorageContractFixture.UNATTACHED_TTL));
        tokens = new EvidenceUploadTokenService(
            new JooqEvidenceUploadTokenRepository(storage.database().dsl(), storage.database().unitOfWork()),
            storage.database().clock());
        return storage;
    }

    private void givenThePunishmentExists() {
        when(punishments.findById(PUNISHMENT)).thenReturn(Optional.of(mock(PunishmentRecord.class)));
    }

    private EvidenceUploadService service(StorageContractFixture storage) {
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(storage.server());
        StoredObjectUrlResolver resolver = mock(StoredObjectUrlResolver.class);
        when(resolver.keyOf(URL)).thenReturn(Optional.of(KEY));
        ObjectStorage objectStorage = mock(ObjectStorage.class);
        when(objectStorage.publicUrl(KEY)).thenReturn(URL);
        PunishmentEvidenceService punishmentEvidence = new PunishmentEvidenceService(storage.database().unitOfWork(),
            storage.database().clock(), punishments, new EvidenceFileAttachments(resolver, storage.files()),
            mock(PunishmentChangePushes.class));
        return new EvidenceUploadService(tokens, new EvidenceUploadAllowance(new BucketPool()),
            mock(PlayerRepository.class), new IssuerNameResolver(mock(StaffRepository.class)), instance,
            new MediaValidationService(mock(StorageLimitPolicy.class)), punishmentEvidence, storage.metadata(),
            mock(UploadOrchestrationService.class), resolver, objectStorage, storage.database().unitOfWork());
    }
}
