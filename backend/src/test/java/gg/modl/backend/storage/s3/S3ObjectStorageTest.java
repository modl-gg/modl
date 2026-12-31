package gg.modl.backend.storage.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObjectExistsException;
import gg.modl.backend.storage.UploadTarget;
import gg.modl.backend.support.MutableClock;
import java.io.ByteArrayInputStream;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.SdkPlugin;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.S3ServiceClientConfiguration;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class S3ObjectStorageTest {
    private static final String BUCKET = "modl";

    private S3Client client;
    private S3Presigner presigner;
    private OperatorNotice notice;
    private S3ObjectStorage storage;

    @BeforeEach
    void setUp() {
        client = mock(S3Client.class);
        presigner = S3Presigner.builder()
            .region(Region.US_EAST_1)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("access", "secret")))
            .endpointOverride(URI.create("http://storage.example.test"))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
        notice = mock(OperatorNotice.class);
        storage = new S3ObjectStorage(client, presigner, BUCKET, "http://cdn.example.test/modl", Clock.systemUTC(), notice);
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(GetBucketVersioningResponse.builder().build());
    }

    @Test
    void presignedUploadsAreCreateOnlyAndListEverySignedHeaderTheClientMustSend() {
        UploadTarget target = storage.presignUpload("modl_instance/evidence/a.png", "image/png", 42);

        assertThat(target.method()).isEqualTo("PUT");
        assertThat(target.headers()).containsEntry("if-none-match", "*").containsEntry("content-type", "image/png");
        assertThat(target.headers().keySet()).noneMatch(name -> name.equalsIgnoreCase("host") || name.equalsIgnoreCase("content-length"));
        assertThat(target.url()).contains("X-Amz-SignedHeaders=").contains("if-none-match");
    }

    @Test
    void downloadsAreShortLivedSignedAttachmentsOfAnUnknownType() {
        ServedObject served = storage.serveDownload("modl_instance/evidence/a.png", "a.png");

        assertThat(served).isInstanceOfSatisfying(ServedObject.Redirect.class, redirect -> assertThat(redirect.url())
            .startsWith("http://storage.example.test/modl/modl_instance/evidence/a.png?")
            .contains("response-content-disposition=attachment")
            .contains("response-content-type=application%2Foctet-stream")
            .contains("X-Amz-Expires=300"));
    }

    @Test
    void directWritesAreCreateOnlyAndAPreconditionFailureMeansTheObjectExists() {
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
            .thenThrow(S3Exception.builder().statusCode(412).message("precondition").build());

        assertThatThrownBy(() -> storage.write("modl_instance/icons_panel/a.png", new ByteArrayInputStream(new byte[] {1}), 1, "image/png"))
            .isInstanceOf(StoredObjectExistsException.class);
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().ifNoneMatch()).isEqualTo("*");
    }

    @Test
    void aStreamedWriteIsSentOnceBecauseItsBodyCannotBeReadAgain() {
        storage.write("modl_instance/bulk/a.bin", new ByteArrayInputStream(new byte[] {1}), 1, "application/octet-stream");

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        List<SdkPlugin> plugins = request.getValue().overrideConfiguration().orElseThrow().plugins();
        assertThat(plugins).containsExactly(S3ObjectStorage.SINGLE_ATTEMPT);
        S3ServiceClientConfiguration.Builder configuration = S3ServiceClientConfiguration.builder();
        plugins.getFirst().configureClient(configuration);
        assertThat(configuration.overrideConfiguration().retryStrategy().orElseThrow().maxAttempts()).isEqualTo(1);
    }

    @Test
    void aWriteThatTimesOutNamesTheEndpointAndTheTimeout() {
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(SdkClientException.builder()
            .message("Unable to execute HTTP request: Read timed out")
            .cause(new SocketTimeoutException("Read timed out"))
            .build());

        assertThatThrownBy(() -> storage.write("modl_instance/bulk/a.bin", new ByteArrayInputStream(new byte[] {1}), 1, "image/png"))
            .isInstanceOf(StorageUnreachableException.class)
            .hasMessage("The S3 endpoint could not be reached: Read timed out");
    }

    @Test
    void anUnknownHostIsNamedAsSuchInsteadOfOnlyByItsName() {
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(SdkClientException.builder()
            .message("Unable to execute HTTP request: minio")
            .cause(new UnknownHostException("minio"))
            .build());

        assertThatThrownBy(() -> storage.stat("modl_instance/bulk/a.bin"))
            .isInstanceOf(StorageUnreachableException.class)
            .hasMessage("The S3 endpoint could not be reached: unknown host minio");
        assertThat(FailureDescriptions.describe(new RuntimeException("wrapper",
            catchThrowable(() -> storage.stat("modl_instance/bulk/a.bin")))))
            .isEqualTo("The S3 endpoint could not be reached: unknown host minio");
    }

    @Test
    void aStatWithoutAnAnswerInTimeSaysSo() {
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(ApiCallTimeoutException.create(5000));

        assertThatThrownBy(() -> storage.stat("modl_instance/bulk/a.bin"))
            .isInstanceOf(StorageUnreachableException.class)
            .hasMessage("The S3 endpoint could not be reached: it did not answer in time");
    }

    @Test
    void aListingThatLosesTheEndpointMidwayFailsAsUnreachable() {
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        when(client.listObjectsV2(any(ListObjectsV2Request.class)))
            .thenReturn(ListObjectsV2Response.builder()
                .contents(S3Object.builder().key("modl_instance/bulk/a.bin").size(1L).build())
                .isTruncated(true)
                .nextContinuationToken("next")
                .build())
            .thenThrow(SdkClientException.builder()
                .message("Unable to execute HTTP request: Connection refused")
                .cause(new ConnectException("Connection refused"))
                .build());

        try (Stream<ListedObject> listed = storage.list("modl_instance/")) {
            Iterator<ListedObject> objects = listed.iterator();

            assertThat(objects.next().key()).isEqualTo("modl_instance/bulk/a.bin");
            assertThatThrownBy(objects::hasNext)
                .isInstanceOf(StorageUnreachableException.class)
                .hasMessage("The S3 endpoint could not be reached: Connection refused");
        }
    }

    @Test
    void theOwnershipMarkerIsCreateOnlyAndAnExistingMarkerIsNotReplaced() {
        assertThat(storage.createOwnershipMarker("modl_instance", "owner")).isTrue();
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
            .thenThrow(S3Exception.builder().statusCode(412).message("precondition").build());

        assertThat(storage.createOwnershipMarker("modl_instance", "other")).isFalse();
        ArgumentCaptor<PutObjectRequest> requests = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client, times(2)).putObject(requests.capture(), any(RequestBody.class));
        assertThat(requests.getAllValues()).allSatisfy(request -> {
            assertThat(request.key()).isEqualTo(OwnershipMarker.key("modl_instance"));
            assertThat(request.ifNoneMatch()).isEqualTo("*");
            assertThat(request.contentLength()).isEqualTo(5L);
        });
    }

    @Test
    void deletionUsesBatchedKeyDeletesWithoutListingVersionsOnUnversionedBuckets() {
        List<String> keys = IntStream.range(0, 1001).mapToObj(index -> "modl_instance/replays/" + index).toList();

        assertThat(storage.deleteAll(keys)).isEmpty();

        ArgumentCaptor<DeleteObjectsRequest> requests = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client, times(2)).deleteObjects(requests.capture());
        assertThat(requests.getAllValues().get(0).delete().objects()).hasSize(1000).allMatch(identifier -> identifier.versionId() == null);
        assertThat(requests.getAllValues().get(1).delete().objects()).hasSize(1);
        verify(client, never()).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    @Test
    void aStatWaitsAtMostItsTimeoutForTheBucket() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(HeadObjectResponse.builder().contentLength(1L).build());

        assertThat(storage.stat("modl_instance/icons_panel/a.png")).isPresent();

        ArgumentCaptor<HeadObjectRequest> request = ArgumentCaptor.forClass(HeadObjectRequest.class);
        verify(client).headObject(request.capture());
        assertThat(request.getValue().overrideConfiguration()).hasValueSatisfying(
            config -> assertThat(config).isEqualTo(S3Requests.STAT));
    }

    @Test
    void everyRequestWithoutAFileBodyIsBoundedAndFileBodiesAreNot() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenReturn(GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class)))
            .thenReturn(ListObjectVersionsResponse.builder().isTruncated(false).build());
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(
            ListObjectsV2Response.builder().contents(S3Object.builder().key("modl_instance/a").size(1L).build())
                .isTruncated(true).nextContinuationToken("next").build(),
            ListObjectsV2Response.builder().isTruncated(false).build());
        when(client.getObjectAsBytes(any(GetObjectRequest.class)))
            .thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), new byte[0]));

        storage.deleteAll(List.of("modl_instance/a"));
        try (Stream<ListedObject> listed = storage.list("modl_instance/")) {
            assertThat(listed.count()).isEqualTo(1);
        }
        storage.readOwnershipMarker("modl_instance");
        storage.createOwnershipMarker("modl_instance", "owner");
        storage.write("modl_instance/bulk/a.bin", new ByteArrayInputStream(new byte[] {1}), 1, "image/png");
        storage.read("modl_instance/bulk/a.bin");

        ArgumentCaptor<DeleteObjectsRequest> deletes = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client).deleteObjects(deletes.capture());
        assertThat(deletes.getValue().overrideConfiguration()).contains(S3Requests.BATCH);
        ArgumentCaptor<ListObjectVersionsRequest> versions = ArgumentCaptor.forClass(ListObjectVersionsRequest.class);
        verify(client).listObjectVersions(versions.capture());
        assertThat(versions.getValue().overrideConfiguration()).contains(S3Requests.BATCH);
        ArgumentCaptor<GetBucketVersioningRequest> versioning = ArgumentCaptor.forClass(GetBucketVersioningRequest.class);
        verify(client).getBucketVersioning(versioning.capture());
        assertThat(versioning.getValue().overrideConfiguration()).contains(S3Requests.METADATA);
        ArgumentCaptor<ListObjectsV2Request> pages = ArgumentCaptor.forClass(ListObjectsV2Request.class);
        verify(client, times(2)).listObjectsV2(pages.capture());
        assertThat(pages.getAllValues()).allSatisfy(page -> assertThat(page.overrideConfiguration().orElseThrow().apiCallTimeout())
            .isPresent()
            .isEqualTo(S3Requests.METADATA.apiCallTimeout()));
        ArgumentCaptor<GetObjectRequest> marker = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(client).getObjectAsBytes(marker.capture());
        assertThat(marker.getValue().overrideConfiguration()).contains(S3Requests.METADATA);
        ArgumentCaptor<GetObjectRequest> file = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(client).getObject(file.capture());
        assertThat(file.getValue().overrideConfiguration()).isEmpty();
        ArgumentCaptor<PutObjectRequest> puts = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client, times(2)).putObject(puts.capture(), any(RequestBody.class));
        assertThat(puts.getAllValues().getFirst().overrideConfiguration()).contains(S3Requests.METADATA);
        assertThat(puts.getAllValues().getLast().overrideConfiguration().orElseThrow().apiCallTimeout()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 503})
    void aServiceThatCannotAnswerNowIsUnreachable(int status) {
        S3Exception busy = refusal(status, "SlowDown");
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(busy);
        when(client.getObject(any(GetObjectRequest.class))).thenThrow(busy);

        assertThatThrownBy(() -> storage.stat("modl_instance/a")).isInstanceOf(StorageUnreachableException.class)
            .hasMessage("The S3 service answered " + status + " SlowDown");
        assertThatThrownBy(() -> storage.read("modl_instance/a")).isInstanceOf(StorageUnreachableException.class);
    }

    @Test
    void aRefusalKeepsItsExceptionAndAMissingObjectStaysMissing() {
        S3Exception denied = refusal(403, "AccessDenied");
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(denied, refusal(404, "NoSuchKey"));
        when(client.getObject(any(GetObjectRequest.class))).thenThrow(denied, refusal(404, "NoSuchKey"));

        assertThatThrownBy(() -> storage.stat("modl_instance/a")).isSameAs(denied);
        assertThat(storage.stat("modl_instance/a")).isEmpty();
        assertThatThrownBy(() -> storage.read("modl_instance/a")).isSameAs(denied);
        assertThatThrownBy(() -> storage.read("modl_instance/a")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aBatchTheEndpointDoesNotAnswerFailsAsUnreachableWithoutReadingTheVersioningState() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class)))
            .thenThrow(SdkClientException.create("network down"), refusal(503, "SlowDown"));

        assertThatThrownBy(() -> storage.deleteAll(List.of("modl_instance/a"))).isInstanceOf(StorageUnreachableException.class);
        assertThatThrownBy(() -> storage.deleteAll(List.of("modl_instance/a"))).isInstanceOf(StorageUnreachableException.class);

        verify(client, never()).getBucketVersioning(any(GetBucketVersioningRequest.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 405})
    void aStoreThatRejectsTheVersioningCallIsUnversionedUntilTheRecheck(int status) {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
        S3ObjectStorage clocked = new S3ObjectStorage(client, presigner, BUCKET, "http://cdn.example.test/modl", clock, notice);
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(refusal(status, "MethodNotAllowed"))
            .thenReturn(GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class)))
            .thenReturn(ListObjectVersionsResponse.builder().isTruncated(false).build());

        assertThat(clocked.deleteAll(List.of("modl_instance/a"))).isEmpty();
        assertThat(clocked.deleteAll(List.of("modl_instance/b"))).isEmpty();
        verify(client, times(1)).getBucketVersioning(any(GetBucketVersioningRequest.class));

        clock.advance(S3BucketVersioning.RECHECK);
        assertThat(clocked.deleteAll(List.of("modl_instance/c"))).isEmpty();
        verify(client, times(2)).getBucketVersioning(any(GetBucketVersioningRequest.class));
        verify(client).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    private static S3Exception refusal(int status, String code) {
        return (S3Exception) S3Exception.builder()
            .statusCode(status)
            .message(code)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode(code).build())
            .build();
    }

    @Test
    void keysTheStoreRejectsAreReportedAsFailures() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder()
            .errors(S3Error.builder().key("modl_instance/b").code("AccessDenied").build())
            .build());

        assertThat(storage.deleteAll(List.of("modl_instance/a", "modl_instance/b"))).containsExactly("modl_instance/b");
    }

    @Test
    void aFailedBatchReportsEveryKeyInIt() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenThrow(refusal(403, "AccessDenied"));

        assertThat(storage.deleteAll(List.of("modl_instance/a", "modl_instance/b")))
            .containsExactlyInAnyOrder("modl_instance/a", "modl_instance/b");
    }

    @Test
    void bucketsWithoutVersioningSupportAreTreatedAsUnversionedOnce() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(S3Exception.builder()
            .statusCode(501)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("NotImplemented").build())
            .build());

        storage.deleteAll(List.of("modl_instance/a"));
        storage.deleteAll(List.of("modl_instance/b"));

        verify(client, times(1)).getBucketVersioning(any(GetBucketVersioningRequest.class));
        verify(client, never()).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    @Test
    void aDeniedVersioningStateIsAnnouncedOnceAndReadAgainOnlyAfterTheRecheck() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
        S3ObjectStorage clocked = new S3ObjectStorage(client, presigner, BUCKET, "http://cdn.example.test/modl", clock, notice);
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(S3Exception.builder()
            .statusCode(403)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").build())
            .build());

        assertThat(clocked.readVersioningState()).isEqualTo(S3BucketVersioning.State.DENIED);
        assertThat(clocked.deleteAll(List.of("modl_instance/a"))).isEmpty();
        assertThat(clocked.deleteAll(List.of("modl_instance/b"))).isEmpty();
        verify(client, times(1)).getBucketVersioning(any(GetBucketVersioningRequest.class));

        clock.advance(S3BucketVersioning.RECHECK);
        assertThat(clocked.deleteAll(List.of("modl_instance/c"))).isEmpty();

        verify(client, times(2)).getBucketVersioning(any(GetBucketVersioningRequest.class));
        verify(notice, times(1)).publish(anyString(), any(Object[].class));
        verify(client, never()).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    @Test
    void keysWhoseVersionsCannotBeCheckedAreReportedAndNotAnnouncedAsMissingPermission() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenThrow(SdkClientException.create("connect timed out"));

        assertThat(storage.deleteAll(List.of("modl_instance/a", "modl_instance/b"))).containsExactly("modl_instance/a", "modl_instance/b");

        verify(notice, never()).publish(anyString(), any(Object[].class));
        verify(client, never()).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    @Test
    void aVersioningReadThatFailsOnceIsTriedAgainSoTheVersionsArePurged() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenThrow(SdkClientException.create("connection reset"))
            .thenReturn(GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class))).thenReturn(ListObjectVersionsResponse.builder().isTruncated(false).build());

        assertThat(storage.deleteAll(List.of("modl_instance/a"))).isEmpty();

        verify(client, times(2)).getBucketVersioning(any(GetBucketVersioningRequest.class));
        verify(client).listObjectVersions(any(ListObjectVersionsRequest.class));
    }

    @Test
    void anUnreachableVersioningStateIsNotCached() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenThrow(SdkClientException.create("connect timed out"));

        storage.deleteAll(List.of("modl_instance/a"));
        storage.deleteAll(List.of("modl_instance/b"));

        verify(client, times(4)).getBucketVersioning(any(GetBucketVersioningRequest.class));
    }

    @Test
    void anEmptyDeleteAsksTheBucketNothing() {
        assertThat(storage.deleteAll(List.of())).isEmpty();

        verify(client, never()).getBucketVersioning(any(GetBucketVersioningRequest.class));
        verify(client, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void aMissingBucketListsNothingAndHasNothingLeftToDelete() {
        NoSuchBucketException missing = NoSuchBucketException.builder()
            .statusCode(404)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode("NoSuchBucket").build())
            .build();
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenThrow(missing);
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenThrow(missing);
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenThrow(missing);

        try (Stream<ListedObject> listed = storage.list("modl_instance/")) {
            assertThat(listed).isEmpty();
        }
        assertThat(storage.deleteAll(List.of("modl_instance/a", "modl_instance/b"))).isEmpty();
        verify(notice, never()).publish(anyString(), any(Object[].class));
    }

    @Test
    void versionedBucketsAlsoPurgeEveryVersionOfADeletedKey() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenReturn(GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class))).thenReturn(ListObjectVersionsResponse.builder()
            .versions(ObjectVersion.builder().key("modl_instance/a").versionId("v1").build(),
                ObjectVersion.builder().key("modl_instance/ab").versionId("v2").build())
            .isTruncated(false)
            .build());

        assertThat(storage.deleteAll(List.of("modl_instance/a"))).isEmpty();

        ArgumentCaptor<DeleteObjectsRequest> requests = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client, times(2)).deleteObjects(requests.capture());
        assertThat(requests.getAllValues().get(1).delete().objects())
            .containsExactly(ObjectIdentifier.builder().key("modl_instance/a").versionId("v1").build());
    }

    @Test
    void theVersionsOfSeveralKeysArePurgedInOneSharedBatchAndFailuresMapBackToTheirKeys() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
            .thenReturn(GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class))).thenAnswer(invocation -> {
            String key = invocation.<ListObjectVersionsRequest>getArgument(0).prefix();
            if (key.equals("modl_instance/c")) {
                throw refusal(403, "AccessDenied");
            }
            return ListObjectVersionsResponse.builder()
                .versions(ObjectVersion.builder().key(key).versionId("v1").build(),
                    ObjectVersion.builder().key(key).versionId("v2").build())
                .isTruncated(false)
                .build();
        });
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(
            DeleteObjectsResponse.builder().build(),
            DeleteObjectsResponse.builder().errors(S3Error.builder().key("modl_instance/b").code("AccessDenied").build()).build());

        assertThat(storage.deleteAll(List.of("modl_instance/a", "modl_instance/b", "modl_instance/c")))
            .containsExactlyInAnyOrder("modl_instance/b", "modl_instance/c");

        ArgumentCaptor<DeleteObjectsRequest> requests = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client, times(2)).deleteObjects(requests.capture());
        assertThat(requests.getAllValues().get(1).delete().objects()).containsExactly(
            ObjectIdentifier.builder().key("modl_instance/a").versionId("v1").build(),
            ObjectIdentifier.builder().key("modl_instance/a").versionId("v2").build(),
            ObjectIdentifier.builder().key("modl_instance/b").versionId("v1").build(),
            ObjectIdentifier.builder().key("modl_instance/b").versionId("v2").build());
    }
}
