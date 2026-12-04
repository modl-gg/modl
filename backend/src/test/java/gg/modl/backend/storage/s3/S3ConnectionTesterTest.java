package gg.modl.backend.storage.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class S3ConnectionTesterTest {
    private static final byte[] PROBE = "modl connection test".getBytes(StandardCharsets.UTF_8);
    private static final String PROBE_KEY = "modl_instance/.modl-connection-test/probe";

    private S3Client client;
    private S3ObjectStorage storage;
    private S3ConnectionTester tester;

    @BeforeEach
    void setUp() {
        client = mock(S3Client.class);
        storage = new S3ObjectStorage(client, mock(S3Presigner.class), "modl", "https://cdn.example.test/modl", Clock.systemUTC(),
            mock(OperatorNotice.class));
        StorageOwnerMarker ownership = mock(StorageOwnerMarker.class);
        when(ownership.inspect(any())).thenReturn(new StorageOwnerMarker.Verdict(false, true, null));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.generateToken()).thenReturn("probe");
        tester = new S3ConnectionTester(ownership, ids, Clock.systemUTC());
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(GetBucketVersioningResponse.builder().build());
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(HeadObjectResponse.builder()
            .contentLength((long) PROBE.length).contentType("text/plain").lastModified(Instant.EPOCH).build());
        when(client.getObject(any(GetObjectRequest.class))).thenAnswer(invocation -> new ResponseInputStream<>(
            GetObjectResponse.builder().build(), AbortableInputStream.create(new ByteArrayInputStream(PROBE))));
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());
    }

    @Test
    void aBucketThatTakesReturnsAndDeletesTheProbePasses() {
        assertThat(tester.exercise(storage).ok()).isTrue();
    }

    @Test
    void aProbeThatCannotBeDeletedFailsAsAccessDenied() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder()
            .errors(S3Error.builder().key(PROBE_KEY).code("AccessDenied").build())
            .build());

        S3ConnectionResult result = tester.exercise(storage);

        assertThat(result.ok()).isFalse();
        assertThat(result.code()).isEqualTo(S3ConnectionResult.ACCESS_DENIED);
    }

    @Test
    void anUnreadableVersioningStateFailsAsAccessDeniedBeforeWriting() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(S3Exception.builder()
            .statusCode(403)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").build())
            .build());

        S3ConnectionResult result = tester.exercise(storage);

        assertThat(result.code()).isEqualTo(S3ConnectionResult.ACCESS_DENIED);
        verify(client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void anUnreachableEndpointWhileReadingTheVersioningStateIsNotReportedAsRefusedKeys() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenThrow(SdkClientException.create("connect timed out"));

        S3ConnectionResult result = tester.exercise(storage);

        assertThat(result.code()).isEqualTo(S3ConnectionResult.UNREACHABLE);
        verify(client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void anEndpointLostWhileWritingTheProbeIsReportedAsUnreachable() {
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
            .thenThrow(SdkClientException.create("Unable to execute HTTP request: Read timed out"));

        S3ConnectionResult result = tester.exercise(storage);

        assertThat(result.code()).isEqualTo(S3ConnectionResult.UNREACHABLE);
    }

    @Test
    void anotherServiceErrorWhileReadingTheVersioningStateKeepsItsCode() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(S3Exception.builder()
            .statusCode(500)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("InternalError").build())
            .build());

        S3ConnectionResult result = tester.exercise(storage);

        assertThat(result.code()).isEqualTo(S3ConnectionResult.FAILED);
        assertThat(result.message()).contains("InternalError");
    }
}
