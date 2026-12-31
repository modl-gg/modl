package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.repository.StorageFile;
import gg.modl.backend.storage.repository.StorageFileRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StoredObjectDeliveryTest {
    private static final String KEY = "modl_instance/ticket/0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11-log.txt";
    private static final ServedObject BUCKET = new ServedObject.Redirect("https://bucket.example.com/" + KEY);

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final StorageFileRepository files = mock(StorageFileRepository.class);
    private final StoredObjectDelivery delivery = new StoredObjectDelivery(storage, files);

    @Test
    void aBucketIsOnlyAskedForFilesThatAreStillRecorded() {
        when(storage.serve(KEY)).thenReturn(BUCKET);
        when(storage.serveDownload(KEY, "log.txt")).thenReturn(BUCKET);
        when(files.findByKey(KEY)).thenReturn(Optional.empty());

        assertThat(delivery.view(KEY)).isEqualTo(new ServedObject.Missing());
        assertThat(delivery.download(KEY)).isEqualTo(new ServedObject.Missing());

        when(files.findByKey(KEY)).thenReturn(Optional.of(new StorageFile(KEY, "log.txt", 1, "text/plain", "ticket", Instant.EPOCH)));

        assertThat(delivery.view(KEY)).isEqualTo(BUCKET);
        assertThat(delivery.download(KEY)).isEqualTo(BUCKET);
    }

    @Test
    void aLocalFileNeedsNoLookup() {
        ServedObject local = new ServedObject.LocalFile(Path.of("log.txt"), new StoredObject(KEY, 1, "text/plain", Instant.EPOCH));
        when(storage.serve(KEY)).thenReturn(local);

        assertThat(delivery.view(KEY)).isEqualTo(local);
        verify(files, never()).findByKey(any());
    }
}
