package gg.modl.backend.storage.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.InstanceSecretsService;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class OldCopyRemovalTest {

    @Test
    void anOldCopyWhoseBucketWasDeletedIsRemovedWithNothingLeftToDelete() {
        S3Client client = mock(S3Client.class);
        NoSuchBucketException missing = NoSuchBucketException.builder()
            .statusCode(404)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("NoSuchBucket").build())
            .build();
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(missing);
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenThrow(missing);
        S3ObjectStorage deletedBucket = new S3ObjectStorage(client, mock(S3Presigner.class), "gone", "https://gone.example.com/files",
            Clock.systemUTC(), new OperatorNotice());
        InstanceSecretsService secrets = mock(InstanceSecretsService.class);
        when(secrets.storageSigningKey()).thenReturn("installation-a");

        OldCopyRemoval.Outcome outcome = new OldCopyRemoval(new StorageOwnerMarker(secrets)).remove(deletedBucket);

        assertThat(outcome.complete()).isTrue();
        assertThat(outcome.removed()).isZero();
    }
}
