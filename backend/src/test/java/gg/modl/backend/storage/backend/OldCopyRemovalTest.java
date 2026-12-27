package gg.modl.backend.storage.backend;

import static gg.modl.backend.storage.backend.StorageTestBackends.put;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.instance.InstanceSecretsService;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class OldCopyRemovalTest {
    private static final String FILE = StorageNamespace.KEY_PREFIX + "tickets/T-1/a.txt";
    private static final String OTHER_FILE = StorageNamespace.KEY_PREFIX + "evidence/E-1/b.txt";
    private static final String MARKER = OwnershipMarker.key(StorageNamespace.NAME);

    @TempDir
    Path localRoot;

    private StorageOwnerMarker ownerMarker;
    private OldCopyRemoval removal;

    @BeforeEach
    void setUp() {
        InstanceSecretsService secrets = mock(InstanceSecretsService.class);
        when(secrets.storageSigningKey()).thenReturn("installation-a");
        ownerMarker = new StorageOwnerMarker(secrets);
        removal = new OldCopyRemoval(ownerMarker, new IdGenerator());
    }

    @Test
    void theBucketInUseUnderAnotherAddressLosesNoFile() {
        InMemoryBucket bucket = new InMemoryBucket();
        S3ObjectStorage live = bucket.open();
        ownerMarker.claim(live);
        put(live, FILE, "evidence");

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.S3, bucket.open(), onS3(live));

        assertThat(outcome).isEqualTo(OldCopyRemoval.Outcome.done(0));
        assertThat(bucket.keys()).containsExactlyInAnyOrder(MARKER, FILE);
    }

    @Test
    void theFilesInAnotherBucketAreDeletedAndTheBucketInUseIsLeftAsItWas() {
        InMemoryBucket left = new InMemoryBucket();
        S3ObjectStorage oldCopy = left.open();
        ownerMarker.claim(oldCopy);
        put(oldCopy, FILE, "evidence");
        put(oldCopy, OTHER_FILE, "more");
        InMemoryBucket inUse = new InMemoryBucket();
        S3ObjectStorage live = inUse.open();
        put(live, FILE, "evidence");

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.S3, oldCopy, onS3(live));

        assertThat(outcome).isEqualTo(OldCopyRemoval.Outcome.done(2));
        assertThat(left.keys()).containsExactly(MARKER);
        assertThat(inUse.keys()).containsExactly(FILE);
    }

    @Test
    void nothingIsDeletedWhenTheStorageInUseCannotBeCompared() {
        InMemoryBucket left = new InMemoryBucket();
        S3ObjectStorage oldCopy = left.open();
        ownerMarker.claim(oldCopy);
        put(oldCopy, FILE, "evidence");
        ObjectStorage unwritable = mock(ObjectStorage.class);
        doThrow(new StorageUnreachableException("The S3 endpoint could not be reached: Connect timed out", new IOException()))
            .when(unwritable).write(anyString(), any(), anyLong(), anyString());

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.S3, oldCopy, onS3(unwritable));

        assertThat(outcome.complete()).isFalse();
        assertThat(outcome.problem()).contains("Connect timed out");
        assertThat(left.keys()).containsExactlyInAnyOrder(MARKER, FILE);
    }

    @Test
    void keysThatAreRefusedBecomeTheReasonInsteadOfAnException() {
        ObjectStorage refusing = mock(ObjectStorage.class);
        when(refusing.readOwnershipMarker(StorageNamespace.NAME))
            .thenThrow(S3Exception.builder().statusCode(403).message("Access Denied").build());

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.S3, refusing, onS3(new InMemoryBucket().open()));

        assertThat(outcome.complete()).isFalse();
        assertThat(outcome.problem()).contains("Access Denied");
        verify(refusing, never()).deleteAll(any());
    }

    @Test
    void aLocalOldCopyIsRemovedWithoutWritingToTheBucketInUse() {
        LocalObjectStorage oldCopy = StorageTestBackends.local(localRoot);
        ownerMarker.claim(oldCopy);
        put(oldCopy, FILE, "evidence");
        ObjectStorage live = mock(ObjectStorage.class);

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.LOCAL, oldCopy, onS3(live));

        assertThat(outcome).isEqualTo(OldCopyRemoval.Outcome.done(1));
        assertThat(oldCopy.exists(FILE)).isFalse();
        verifyNoInteractions(live);
    }

    @Test
    void anOldCopyWhoseFilesCannotBeListedIsNotReportedAsRemoved() {
        String owner = ownerOf(new InMemoryBucket().open());
        ObjectStorage unreadable = mock(ObjectStorage.class);
        when(unreadable.readOwnershipMarker(StorageNamespace.NAME)).thenReturn(Optional.of(owner));
        when(unreadable.list(StorageNamespace.KEY_PREFIX))
            .thenThrow(new UncheckedIOException("The stored files in /data cannot be read", new IOException("Permission denied")));

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.LOCAL, unreadable, onS3(mock(ObjectStorage.class)));

        assertThat(outcome.complete()).isFalse();
    }

    private String ownerOf(ObjectStorage storage) {
        ownerMarker.claim(storage);
        return storage.readOwnershipMarker(StorageNamespace.NAME).orElseThrow();
    }

    private static StorageRoute onS3(ObjectStorage live) {
        return new StorageRoute.Stable(StorageType.S3, live);
    }

    @Test
    void anOldCopyWhoseBucketWasDeletedIsRemovedWithNothingLeftToDelete() {
        S3Client client = mock(S3Client.class);
        NoSuchBucketException missing = NoSuchBucketException.builder()
            .statusCode(404)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("NoSuchBucket").build())
            .build();
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(missing);
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(missing);
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenThrow(missing);
        S3ObjectStorage deletedBucket = new S3ObjectStorage(client, mock(S3Presigner.class), "gone", "https://gone.example.com/files",
            Clock.systemUTC(), new OperatorNotice());

        OldCopyRemoval.Outcome outcome = removal.remove(StorageType.S3, deletedBucket, onS3(new InMemoryBucket().open()));

        assertThat(outcome.complete()).isTrue();
        assertThat(outcome.removed()).isZero();
    }
}
