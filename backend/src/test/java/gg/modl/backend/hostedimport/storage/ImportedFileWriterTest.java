package gg.modl.backend.hostedimport.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.archive.ArchiveManifest.StoredObjectRecord;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadLimits;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.Test;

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
