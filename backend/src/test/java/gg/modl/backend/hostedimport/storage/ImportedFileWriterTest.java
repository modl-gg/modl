package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.archive.ArchiveManifest.StoredObjectRecord;
import gg.modl.backend.hostedimport.archive.HostedArchive;
import gg.modl.backend.hostedimport.archive.VerifiedEntryStream;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageUnavailableException;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadLimits;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class ImportedFileWriterTest {
    private static final String KEY = "modl_instance/evidence/a.bin";
    private static final byte[] CONTENT = "the stored object".getBytes(StandardCharsets.UTF_8);

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final ImportedFileWriter writer = new ImportedFileWriter(storage, mock(UploadLimits.class), mock(ConfirmedStorageTotal.class));

    ImportedFileWriterTest() {
        when(storage.stat(KEY)).thenReturn(Optional.of(new StoredObject(KEY, CONTENT.length, "application/octet-stream", Instant.EPOCH)));
        when(storage.read(KEY)).thenAnswer(invocation -> new FailsAfterClose(new ByteArrayInputStream(CONTENT)));
    }

    @Test
    void aReaderThatStopsEarlyAndClosesTheStreamStillGetsTheWholeObjectVerified() {
        Optional<Integer> first = writer.readStored(planned(sha256(CONTENT)), stored -> {
            int value = stored.read();
            stored.close();
            return value;
        });

        assertThat(first).contains((int) 't');
    }

    @Test
    void aReaderResultCountsOnlyWhenTheObjectIsThePlannedOne() {
        Optional<Integer> first = writer.readStored(planned(sha256("another object".getBytes(StandardCharsets.UTF_8))), InputStream::read);

        assertThat(first).isEmpty();
    }

    @Test
    void anObjectThatVanishesBeforeItIsReadIsNotStored() {
        doThrow(new ResourceNotFoundException("Object not found")).when(storage).read(KEY);

        Optional<Integer> first = writer.readStored(planned(sha256(CONTENT)), InputStream::read);

        assertThat(first).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("storageFailures")
    void aStorageThatDoesNotAnswerAReadStopsTheImport(RuntimeException failure) {
        doThrow(failure).when(storage).read(KEY);

        assertStorageUnavailable(() -> writer.readStored(planned(sha256(CONTENT)), InputStream::read));
    }

    @ParameterizedTest
    @MethodSource("storageFailures")
    void aStorageThatDoesNotAnswerTheComparisonIsNoFileConflict(RuntimeException failure) {
        doThrow(failure).when(storage).read(KEY);

        assertStorageUnavailable(() -> writer.write(mock(HostedArchive.class), planned(sha256(CONTENT)), 0));
    }

    @Test
    void aDamagedFileThatCannotBeRemovedStillFailsAsDamaged() throws IOException {
        VerifiedEntryStream source = mock(VerifiedEntryStream.class);
        doThrow(new ImportFailure(ImportReason.ARCHIVE_CHECKSUM)).when(source).drainAndVerify();
        PlannedObject planned = planned(sha256(CONTENT));
        HostedArchive archive = mock(HostedArchive.class);
        when(archive.open(planned.source().path(), planned.source().size(), planned.source().sha256())).thenReturn(source);
        when(storage.stat(KEY)).thenReturn(Optional.empty());
        StorageUnavailableException notDeleted = new StorageUnavailableException(Duration.ofSeconds(10));
        doThrow(notDeleted).when(storage).delete(KEY);

        assertThatThrownBy(() -> writer.write(archive, planned, 0))
            .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason()).isEqualTo(ImportReason.ARCHIVE_CHECKSUM))
            .hasSuppressedException(notDeleted);
    }

    private static Stream<RuntimeException> storageFailures() {
        return Stream.of(
            new StorageUnavailableException(Duration.ofSeconds(10)),
            new StorageUnreachableException("The S3 service answered 503 SlowDown", new IOException("503")));
    }

    private static void assertStorageUnavailable(ThrowingCallable call) {
        assertThatThrownBy(call)
            .isInstanceOfSatisfying(ImportFailure.class, failure -> assertThat(failure.reason()).isEqualTo(ImportReason.STORAGE_UNAVAILABLE));
    }

    private static PlannedObject planned(String sha256) {
        return new PlannedObject(new StoredObjectRecord("evidence/a.bin", CONTENT.length, "application/octet-stream", sha256),
            KEY, "application/octet-stream");
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class FailsAfterClose extends FilterInputStream {
        private boolean closed;

        private FailsAfterClose(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            requireOpen();
            return super.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            requireOpen();
            return super.read(buffer, offset, length);
        }

        @Override
        public void close() {
            closed = true;
        }

        private void requireOpen() throws IOException {
            if (closed) {
                throw new IOException("closed");
            }
        }
    }
}
