package gg.modl.backend.storage.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.storage.backend.SwitchableObjectStorage;
import gg.modl.backend.storage.backend.SwitchableStorageFixtures;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.storage.repository.StorageFile;
import gg.modl.backend.storage.repository.StorageFileRepository;
import gg.modl.backend.storage.repository.StorageReservationRepository;
import gg.modl.backend.storage.service.SignedUploadReceiver;
import gg.modl.backend.storage.service.StoredObjectDelivery;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import software.amazon.awssdk.core.exception.SdkClientException;

class ObjectStorageControllerTest {
    private static final String IMAGE_KEY = "modl_instance/evidence/PUN-1/abc-shot.png";
    private static final String TEXT_KEY = "modl_instance/tickets/T-1/abc-notes.txt";

    @TempDir
    Path root;
    @TempDir
    Path movedRoot;

    private LocalObjectStorage storage;
    private StorageReservationRepository reservationRepository;
    private StorageFileRepository files;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        storage = new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
        reservationRepository = mock(StorageReservationRepository.class);
        files = mock(StorageFileRepository.class);
        mockMvc = mockMvc(SwitchableStorageFixtures.stable(StorageType.LOCAL, storage));
    }

    @Test
    void anOldCopyIsNotServedAfterAMove() throws Exception {
        storage.write(TEXT_KEY, new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), 2, "text/plain");
        LocalObjectStorage moved = new LocalObjectStorage(movedRoot, new UploadSigner(() -> "signing-key"), Clock.systemUTC());

        mockMvc(SwitchableStorageFixtures.movedTo(StorageType.LOCAL, moved, storage))
            .perform(get(StoredObjectRoute.of(TEXT_KEY)))
            .andExpect(status().isNotFound());
    }

    @Test
    void anObjectInABucketIsRedirectedThereAfterAMove() throws Exception {
        storage.write(IMAGE_KEY, new ByteArrayInputStream("png".getBytes(StandardCharsets.UTF_8)), 3, "image/png");
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.serve(IMAGE_KEY)).thenReturn(new ServedObject.Redirect("https://cdn.example.com/modl/" + IMAGE_KEY));
        record(IMAGE_KEY);

        mockMvc(SwitchableStorageFixtures.movedTo(StorageType.S3, bucket, storage))
            .perform(get(StoredObjectRoute.of(IMAGE_KEY)))
            .andExpect(status().isFound())
            .andExpect(header().string("Location", "https://cdn.example.com/modl/" + IMAGE_KEY))
            .andExpect(header().string("Cache-Control", "private"));
    }

    @Test
    void aFileStillInLocalStorageIsServedWhileTheBucketItMovesToDoesNotAnswer() throws Exception {
        storage.write(IMAGE_KEY, new ByteArrayInputStream("png".getBytes(StandardCharsets.UTF_8)), 3, "image/png");
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(any())).thenThrow(new StorageUnreachableException("The S3 endpoint could not be reached: Connect timed out",
            SdkClientException.create("Connect timed out")));

        mockMvc(SwitchableStorageFixtures.moving(StorageType.LOCAL, storage, StorageType.S3, bucket))
            .perform(get(StoredObjectRoute.of(IMAGE_KEY)))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "image/png"));
    }

    @Test
    void anImageIsShownUnlessItIsDownloaded() throws Exception {
        storage.write(IMAGE_KEY, new ByteArrayInputStream("png".getBytes(StandardCharsets.UTF_8)), 3, "image/png");

        mockMvc.perform(get(StoredObjectRoute.of(IMAGE_KEY)))
            .andExpect(header().string("Content-Disposition", startsWith("inline")));
        mockMvc.perform(get(StoredObjectRoute.of(IMAGE_KEY)).param("download", "true"))
            .andExpect(header().string("Content-Disposition", startsWith("attachment")));
    }

    @Test
    void aReplayIsNeverServed() throws Exception {
        String replay = "modl_instance/replays/r1.modlreplay";
        storage.write(replay, new ByteArrayInputStream(new byte[] {1}), 1, "application/octet-stream");

        mockMvc.perform(get(StoredObjectRoute.of(replay))).andExpect(status().isNotFound());
    }

    private MockMvc mockMvc(SwitchableObjectStorage routed) {
        SignedUploadReceiver receiver = new SignedUploadReceiver(storage, reservationRepository);
        return MockMvcBuilders.standaloneSetup(new ObjectStorageController(new StoredObjectDelivery(routed, files), receiver)).build();
    }

    @Test
    void signedUploadsAreStoredAndServedInlineWithASandboxPolicy() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 9);

        mockMvc.perform(put(URI.create(target.url())).contentType("image/png").content("png-bytes".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk());

        mockMvc.perform(get(storage.publicUrl(IMAGE_KEY)))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "image/png"))
            .andExpect(header().string("Content-Security-Policy", "sandbox; default-src 'none'"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(result -> assertThat(result.getResponse().getHeader("Content-Disposition")).startsWith("inline"));
        verify(reservationRepository).markLanded(IMAGE_KEY);
    }

    @Test
    void nonMediaObjectsAreServedAsAttachments() throws Exception {
        storage.write(TEXT_KEY, new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), 2, "text/plain");

        mockMvc.perform(get(storage.publicUrl(TEXT_KEY)))
            .andExpect(status().isOk())
            .andExpect(result -> assertThat(result.getResponse().getHeader("Content-Disposition")).startsWith("attachment"));
    }

    @Test
    void aDownloadIsAnAttachmentWithTheOriginalFileName() throws Exception {
        String key = "modl_instance/evidence/PUN-1/0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11-shot.png";
        storage.write(key, new ByteArrayInputStream("png".getBytes(StandardCharsets.UTF_8)), 3, "image/png");

        mockMvc.perform(get(StoredObjectRoute.of(key)).param("download", "true"))
            .andExpect(status().isOk())
            .andExpect(result -> assertThat(result.getResponse().getHeader("Content-Disposition"))
                .startsWith("attachment").contains("shot.png").doesNotContain("0b7f7a44"));
    }

    @Test
    void aDownloadFromABucketIsRedirectedWithTheOriginalFileName() throws Exception {
        String key = "modl_instance/evidence/PUN-1/0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11-shot.png";
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.serveDownload(key, "shot.png")).thenReturn(new ServedObject.Redirect("https://bucket.example.com/signed"));
        record(key);

        mockMvc(SwitchableStorageFixtures.stable(StorageType.S3, bucket))
            .perform(get(StoredObjectRoute.of(key)).param("download", "true"))
            .andExpect(status().isFound())
            .andExpect(header().string("Location", "https://bucket.example.com/signed"));
    }

    @Test
    void aReplayIsNeverDownloaded() throws Exception {
        String replay = "modl_instance/replays/r1.modlreplay";
        storage.write(replay, new ByteArrayInputStream(new byte[] {1}), 1, "application/octet-stream");

        mockMvc.perform(get(StoredObjectRoute.of(replay)).param("download", "true")).andExpect(status().isNotFound());
    }

    @Test
    void uploadsWithoutAValidSignatureAreForbidden() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 4);

        mockMvc.perform(put(URI.create(target.url().replace("len=4", "len=4096"))).contentType("image/png").content(new byte[4096]))
            .andExpect(status().isForbidden());
        assertThat(storage.exists(IMAGE_KEY)).isFalse();
        verify(reservationRepository, never()).markLanded(any());
    }

    @Test
    void uploadsLargerThanTheGrantAreRejected() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 4);

        mockMvc.perform(put(URI.create(target.url())).contentType("image/png").content(new byte[5]))
            .andExpect(status().is(413));
    }

    @Test
    void uploadsShorterThanTheGrantAreRejected() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 8);

        mockMvc.perform(put(URI.create(target.url())).contentType("image/png").content(new byte[5]))
            .andExpect(status().isBadRequest());
        assertThat(storage.exists(IMAGE_KEY)).isFalse();
    }

    @Test
    void aSignedUrlCannotOverwriteAnExistingObject() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 4);
        mockMvc.perform(put(URI.create(target.url())).contentType("image/png").content("abcd".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk());

        mockMvc.perform(put(URI.create(target.url())).contentType("image/png").content("wxyz".getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isConflict());
        try (InputStream input = storage.read(IMAGE_KEY)) {
            assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("abcd");
        }
    }

    @Test
    void uploadsWithAnotherContentTypeAreRejected() throws Exception {
        UploadTarget target = storage.presignUpload(IMAGE_KEY, "image/png", 16);

        mockMvc.perform(put(URI.create(target.url())).contentType("text/html").content(new byte[4]))
            .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void anotherCaseOfAKeyIsNotServed() throws Exception {
        storage.write(TEXT_KEY, new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), 2, "text/plain");

        mockMvc.perform(get(storage.publicUrl(TEXT_KEY.replace("notes", "NOTES")))).andExpect(status().isNotFound());
    }

    @Test
    void missingObjectsAreNotFound() throws Exception {
        mockMvc.perform(get("/v1/storage/objects/modl_instance/evidence/missing.png")).andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/storage/objects/../etc/passwd")).andExpect(status().isNotFound());
    }

    private void record(String key) {
        when(files.findByKey(key)).thenReturn(Optional.of(new StorageFile(key, "shot.png", 3, "image/png", "evidence", Instant.EPOCH)));
    }
}
