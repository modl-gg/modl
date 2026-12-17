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
import gg.modl.backend.replay.service.ReplayValidationGate;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StorageDeletionService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ImportedReplayFilesTest {
    private static final String KEY = "modl_instance/replays/r1.modlreplay";
    private static final String ATTACHMENT_KEY = "modl_instance/tickets/t1/a.png";
    private static final byte[] NOT_A_REPLAY = {1, 2, 3, 4, 5, 6, 7};

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final ImportedFileWriter writer = mock(ImportedFileWriter.class);
    private final StorageDeletionService deletions = mock(StorageDeletionService.class);
    private final Server server = mock(Server.class);
    private final PlannedObject planned = new PlannedObject(new StoredObjectRecord("replays/r1.modlreplay", 7, "application/octet-stream", "0".repeat(64)),
        KEY, "application/octet-stream");
    private final ReplayValidationGate gate = new ReplayValidationGate();
    private final ImportedReplayFiles files = new ImportedReplayFiles(storage, writer, new ReplayFileValidator(), gate, deletions);

    ImportedReplayFilesTest() {
        when(writer.isStored(planned)).thenReturn(true);
    }

    @Test
    void aReplayThatPassesItsScanReportsItsVersionAndStays() {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(LegacyReplays.minimal(3)));

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Kept(3));
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void aReplayThatFailsItsScanIsDeleted() {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(NOT_A_REPLAY));

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Refused(true));
        verify(deletions).delete(server, List.of(KEY));
    }

    @Test
    void aFileOutsideTheReplayFolderThatFailsTheScanIsRefusedButNeverDeleted() {
        PlannedObject attachment = new PlannedObject(new StoredObjectRecord("tickets/t1/a.png", 7, "image/png", "0".repeat(64)),
            ATTACHMENT_KEY, "image/png");
        when(writer.isStored(attachment)).thenReturn(true);
        when(storage.read(ATTACHMENT_KEY)).thenReturn(new ByteArrayInputStream(NOT_A_REPLAY));

        assertThat(files.check(server, attachment)).isEqualTo(new ReplayFileVerdict.Refused(false));
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void aFileTheImportDidNotStoreIsMissingAndNeitherReadNorDeleted() {
        when(writer.isStored(planned)).thenReturn(false);

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Missing());
        verify(storage, never()).read(KEY);
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void anImportScanWaitsForTheValidationGateAndReleasesIt() throws Exception {
        when(storage.read(KEY)).thenReturn(new ByteArrayInputStream(LegacyReplays.minimal(3)));
        List<ReplayValidationGate.Permit> held = List.of(gate.tryEnter().orElseThrow(), gate.tryEnter().orElseThrow());
        CompletableFuture<ReplayFileVerdict> waiting = CompletableFuture.supplyAsync(() -> files.check(server, planned));

        Thread.sleep(100);
        assertThat(waiting).isNotDone();
        held.getFirst().close();

        assertThat(waiting.get(5, TimeUnit.SECONDS)).isEqualTo(new ReplayFileVerdict.Kept(3));
        held.getLast().close();
        assertThat(gate.tryEnter()).isPresent();
    }

    @Test
    void aStorageFailurePausesTheImport() {
        when(storage.read(KEY)).thenThrow(new UncheckedIOException(new IOException("connection reset")));

        assertThatThrownBy(() -> files.check(server, planned))
            .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason()).isEqualTo(ImportReason.STORAGE_UNAVAILABLE));
    }
}
