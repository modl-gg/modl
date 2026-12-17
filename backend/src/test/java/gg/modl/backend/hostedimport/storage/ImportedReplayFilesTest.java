package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.LegacyReplays;
import gg.modl.backend.hostedimport.archive.ArchiveManifest.StoredObjectRecord;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.replay.service.ReplayFileValidator;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StorageDeletionService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class ImportedReplayFilesTest {
    private static final String KEY = "modl_instance/replays/r1.modlreplay";

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final ImportedFileWriter writer = mock(ImportedFileWriter.class);
    private final StorageDeletionService deletions = mock(StorageDeletionService.class);
    private final Server server = mock(Server.class);
    private final PlannedObject planned = new PlannedObject(new StoredObjectRecord("replays/r1.modlreplay", 7, "application/octet-stream", "0".repeat(64)),
        KEY, "application/octet-stream");
    private final ImportedReplayFiles files = new ImportedReplayFiles(storage, writer, new ReplayFileValidator(), deletions);

    ImportedReplayFilesTest() {
        when(storage.exists(KEY)).thenReturn(true);
    }

    @Test
    void aReplayThatPassesItsScanReportsItsVersionAndStays() {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(LegacyReplays.minimal(3)));

        assertThat(files.formatVersion(server, planned)).isEqualTo(OptionalInt.of(3));
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void aReplayThatFailsItsScanIsDeletedWhenTheImportStoredIt() {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3, 4, 5, 6, 7}));
        when(writer.isStored(planned)).thenReturn(true);

        assertThat(files.formatVersion(server, planned)).isEmpty();
        verify(deletions).delete(server, List.of(KEY));
    }

    @Test
    void anObjectTheImportDidNotStoreIsNeverDeleted() {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3, 4, 5, 6, 7}));
        when(writer.isStored(planned)).thenReturn(false);

        assertThat(files.formatVersion(server, planned)).isEmpty();
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void aMissingObjectIsNotKeptAndNotRead() {
        when(storage.exists(KEY)).thenReturn(false);

        assertThat(files.formatVersion(server, planned)).isEmpty();
        verify(storage, never()).read(KEY);
    }

    @Test
    void aStorageFailurePausesTheImport() {
        when(storage.read(KEY)).thenThrow(new UncheckedIOException(new IOException("connection reset")));

        assertThatThrownBy(() -> files.formatVersion(server, planned))
            .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason()).isEqualTo(ImportReason.STORAGE_UNAVAILABLE));
    }
}
