package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.player.service.PunishmentQueryService.UploadedEvidenceItem;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PunishmentEvidenceServiceTest {
    private static final String PUNISHMENT = "PUN-1";
    private static final String KEY = "modl_instance/evidence/PUN-1/file.png";
    private static final String URL = "/v1/storage/objects/" + KEY;
    private static final List<UploadedEvidenceItem> UPLOADED = List.of(new UploadedEvidenceItem(URL, "file.png", "image/png", 42L));

    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final StorageFileRepository storageFiles = mock(StorageFileRepository.class);
    private final StoredObjectUrlResolver urls = mock(StoredObjectUrlResolver.class);
    private final Server server = TestServers.server("server", "admin@example.com");
    private final PunishmentEvidenceService service = new PunishmentEvidenceService(new ImmediateUnitOfWork(),
        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), punishments, new EvidenceFileAttachments(urls, storageFiles),
        mock(PunishmentRealtimePublisher.class));

    @BeforeEach
    void setUp() {
        when(punishments.findById(PUNISHMENT)).thenReturn(Optional.of(mock(PunishmentRecord.class)));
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

        assertThatThrownBy(() -> service.addEvidence(server, PUNISHMENT, URL, "Moderator", null))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(EvidenceFileAttachments.UPLOAD_MISSING));
    }
}
