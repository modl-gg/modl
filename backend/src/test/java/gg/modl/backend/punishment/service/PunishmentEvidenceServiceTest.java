package gg.modl.backend.punishment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.data.UploadedEvidenceItem;
import gg.modl.backend.punishment.dto.request.AddEvidenceRequest;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PunishmentEvidenceServiceTest {
    private static final String PUNISHMENT = "PUN-1";
    private static final String KEY = "modl_instance/evidence/PUN-1/file.png";
    private static final String URL = "/v1/storage/objects/" + KEY;
    private static final UUID OWNER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final PunishmentRecord RECORD = new PunishmentRecord("player-1", OWNER.toString(), "Steve",
        PunishmentStore.draft(PUNISHMENT, PunishmentStore.BAN, null, PunishmentStore.NOW, null), 0);
    private static final List<UploadedEvidenceItem> UPLOADED = List.of(new UploadedEvidenceItem(URL, "file.png", "image/png", 42L));

    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final StorageFileRepository storageFiles = mock(StorageFileRepository.class);
    private final StoredObjectUrlResolver urls = mock(StoredObjectUrlResolver.class);
    private final PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final Server server = TestServers.server("server", "admin@example.com");
    private final PunishmentEvidenceService service = new PunishmentEvidenceService(unitOfWork,
        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), punishments, new EvidenceFileAttachments(urls, storageFiles),
        new PunishmentChangePushes(unitOfWork, punishments, realtime));

    @BeforeEach
    void setUp() {
        when(punishments.findById(PUNISHMENT)).thenReturn(Optional.of(RECORD));
        when(urls.keyOf(URL)).thenReturn(Optional.of(KEY));
    }

    @Test
    void uploadedEvidenceMarksItsFilesAttachedOnce() {
        when(storageFiles.markAttached(List.of(KEY))).thenReturn(1);

        assertThat(service.addUploadedEvidence(server, PUNISHMENT, "Moderator", null, UPLOADED).status())
            .isEqualTo(PunishmentOperationStatus.SUCCESS);

        verify(storageFiles, times(1)).markAttached(anyCollection());
    }

    @Test
    void aFileRemovedBeforeItIsAttachedIsRefusedWithoutARetry() {
        when(storageFiles.markAttached(List.of(KEY))).thenReturn(0);

        assertThatThrownBy(() -> service.addUploadedEvidence(server, PUNISHMENT, "Moderator", null, UPLOADED))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(EvidenceFileAttachments.UPLOAD_MISSING));
    }

    @Test
    void evidenceLinkedToAFileThatIsNoLongerStoredIsRefusedOnEveryPath() {
        when(storageFiles.markAttached(List.of(KEY))).thenReturn(0);

        List<ThrowingCallable> paths = List.of(
            () -> service.addEvidence(server, PUNISHMENT, URL, "Moderator", null),
            () -> service.addEvidence(server, OWNER, PUNISHMENT, evidence(URL)),
            () -> service.addUploadedEvidence(server, PUNISHMENT, "Moderator", null, UPLOADED));

        for (ThrowingCallable path : paths) {
            assertThatThrownBy(path).isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(EvidenceFileAttachments.UPLOAD_MISSING));
        }
        verifyNoInteractions(realtime);
    }

    @Test
    void everyWriteIsPublishedOnceAfterItsUnit() {
        when(storageFiles.markAttached(List.of(KEY))).thenReturn(1);
        doAnswer(call -> {
            assertThat(unitOfWork.insideWrite()).isFalse();
            return null;
        }).when(realtime).punishmentDetailsChanged(server, RECORD);
        List<Runnable> writes = List.of(
            () -> service.addEvidence(server, PUNISHMENT, URL, "Moderator", "staff-1"),
            () -> service.addEvidence(server, OWNER, PUNISHMENT, evidence(URL)),
            () -> service.addUploadedEvidence(server, PUNISHMENT, "Moderator", "staff-1", UPLOADED),
            () -> service.addPunishmentNote(server, PUNISHMENT, "Seen on video", "Moderator", "staff-1"),
            () -> service.addPunishmentNote(server, OWNER, PUNISHMENT, "Seen on video", "Moderator", "staff-1"));

        for (Runnable write : writes) {
            clearInvocations(realtime);
            write.run();
            verify(realtime, times(1)).punishmentDetailsChanged(server, RECORD);
        }
    }

    @Test
    void thePunishmentOfAnotherPlayerIsNotFoundAndNothingIsWritten() {
        UUID someoneElse = UUID.randomUUID();

        assertThatThrownBy(() -> service.addEvidence(server, someoneElse, PUNISHMENT, evidence(URL)))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.addPunishmentNote(server, someoneElse, PUNISHMENT, "note", "Moderator", "staff-1"))
            .isInstanceOf(ResourceNotFoundException.class);

        verify(punishments, never()).appendEvidence(anyString(), anyList(), any());
        verify(punishments, never()).appendNote(anyString(), any());
        verifyNoInteractions(storageFiles, realtime);
    }

    @Test
    void anUnknownPunishmentIsNotFoundAndNothingIsPublished() {
        assertThat(service.addEvidence(server, "UNKNOWN1", URL, "Moderator", null).status())
            .isEqualTo(PunishmentOperationStatus.NOT_FOUND);
        assertThat(service.addUploadedEvidence(server, "UNKNOWN1", "Moderator", null, UPLOADED).status())
            .isEqualTo(PunishmentOperationStatus.NOT_FOUND);
        assertThat(service.addPunishmentNote(server, "UNKNOWN1", "note", "Moderator", null).status())
            .isEqualTo(PunishmentOperationStatus.NOT_FOUND);

        verifyNoInteractions(storageFiles, realtime);
    }

    @Test
    void theOwnPunishmentKeepsTheEvidenceWithItsStoredIssuer() {
        when(storageFiles.markAttached(List.of(KEY))).thenReturn(1);

        service.addEvidence(server, OWNER, PUNISHMENT, evidence(URL));

        verify(punishments).appendEvidence(eq(PUNISHMENT), argThat(appended -> appended.size() == 1
            && "staff-1".equals(appended.getFirst().uploadedById()) && appended.getFirst().uploadedBy() == null), isNull());
        verify(storageFiles).markAttached(List.of(KEY));
    }

    @Test
    void anUnsafeUrlIsRefusedBeforeAnythingIsRead() {
        String unsafe = "javascript:alert(1)";

        assertThatThrownBy(() -> service.addEvidence(server, PUNISHMENT, unsafe, "Moderator", null))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.addEvidence(server, OWNER, PUNISHMENT, evidence(unsafe)))
            .isInstanceOf(ValidationException.class);

        verifyNoInteractions(punishments, storageFiles, realtime);
    }

    private static AddEvidenceRequest evidence(String url) {
        return new AddEvidenceRequest(null, "url", "Moderator", "staff-1", url, null, null, null);
    }
}
