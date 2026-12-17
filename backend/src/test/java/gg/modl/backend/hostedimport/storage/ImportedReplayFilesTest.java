package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadLimits;
import gg.modl.backend.storage.service.StorageDeletionService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ImportedReplayFilesTest {
    private static final String KEY = "modl_instance/replays/r1.modlreplay";
    private static final String ATTACHMENT_KEY = "modl_instance/tickets/t1/a.png";
    private static final byte[] REPLAY = LegacyReplays.minimal(3);
    private static final byte[] NOT_A_REPLAY = {1, 2, 3, 4, 5, 6, 7};

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final StorageDeletionService deletions = mock(StorageDeletionService.class);
    private final Server server = mock(Server.class);
    private final ReplayValidationGate gate = new ReplayValidationGate();
    private final ImportedFileWriter writer = new ImportedFileWriter(storage, mock(UploadLimits.class), mock(ConfirmedStorageTotal.class));
    private final ImportedReplayFiles files = new ImportedReplayFiles(writer, new ReplayFileValidator(), gate, deletions);

    @Test
    void aReplayThatPassesItsScanIsReadOnceAndReportsItsVersion() {
        PlannedObject planned = stored(KEY, REPLAY);

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Kept(3));
        verify(storage, times(1)).read(KEY);
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void aReplayThatFailsItsScanIsDeleted() {
        PlannedObject planned = stored(KEY, NOT_A_REPLAY);

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Refused(true));
        verify(deletions).delete(server, List.of(KEY));
    }

    @Test
    void aFileOutsideTheReplayFolderThatFailsTheScanIsRefusedButNeverDeleted() {
        PlannedObject attachment = stored(ATTACHMENT_KEY, NOT_A_REPLAY);

        assertThat(files.check(server, attachment)).isEqualTo(new ReplayFileVerdict.Refused(false));
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void anAbsentFileIsMissingAndNeverRead() {
        PlannedObject planned = planned(KEY, REPLAY);
        when(storage.stat(KEY)).thenReturn(Optional.empty());

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Missing());
        verify(storage, never()).read(KEY);
    }

    @Test
    void anObjectOfAnotherSizeIsMissingAndNeverRead() {
        PlannedObject planned = planned(KEY, REPLAY);
        when(storage.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, REPLAY.length + 1L, "application/octet-stream", Instant.EPOCH)));

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Missing());
        verify(storage, never()).read(KEY);
    }

    @Test
    void aConflictingObjectIsMissingEvenWhenItPassesTheScanAndIsNeverDeleted() {
        byte[] other = LegacyReplays.minimal(4);
        PlannedObject planned = new PlannedObject(new StoredObjectRecord("replays/r1.modlreplay", other.length, "application/octet-stream",
            sha256(LegacyReplays.minimal(2))), KEY, "application/octet-stream");
        serve(KEY, other);

        assertThat(files.check(server, planned)).isEqualTo(new ReplayFileVerdict.Missing());
        verify(deletions, never()).delete(any(), any());
    }

    @Test
    void anImportScanWaitsForTheValidationGateAndReleasesIt() throws Exception {
        PlannedObject planned = stored(KEY, REPLAY);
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
        PlannedObject planned = planned(KEY, REPLAY);
        when(storage.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, REPLAY.length, "application/octet-stream", Instant.EPOCH)));
        when(storage.read(KEY)).thenThrow(new UncheckedIOException(new IOException("connection reset")));

        assertThatThrownBy(() -> files.check(server, planned))
            .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason()).isEqualTo(ImportReason.STORAGE_UNAVAILABLE));
    }

    private PlannedObject stored(String key, byte[] content) {
        serve(key, content);
        return planned(key, content);
    }

    private void serve(String key, byte[] content) {
        when(storage.stat(key)).thenReturn(Optional.of(new StoredObject(key, content.length, "application/octet-stream", Instant.EPOCH)));
        when(storage.read(key)).thenAnswer(invocation -> new ByteArrayInputStream(content));
    }

    private static PlannedObject planned(String key, byte[] content) {
        String relative = key.substring("modl_instance/".length());
        return new PlannedObject(new StoredObjectRecord(relative, content.length, "application/octet-stream", sha256(content)),
            key, "application/octet-stream");
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
