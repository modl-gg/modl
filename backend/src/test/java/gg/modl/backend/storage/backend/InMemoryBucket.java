package gg.modl.backend.storage.backend;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

final class InMemoryBucket {
    private static final int NOT_FOUND = 404;
    private static final int PRECONDITION_FAILED = 412;

    private final Map<String, byte[]> objects = new ConcurrentSkipListMap<>();

    Set<String> keys() {
        return Set.copyOf(objects.keySet());
    }

    S3ObjectStorage open() {
        S3Client client = mock(S3Client.class);
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
            .thenAnswer(invocation -> put(invocation.getArgument(0), invocation.getArgument(1)));
        when(client.headObject(any(HeadObjectRequest.class))).thenAnswer(invocation -> head(invocation.getArgument(0)));
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenAnswer(invocation -> bytes(invocation.getArgument(0)));
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenAnswer(invocation -> delete(invocation.getArgument(0)));
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(GetBucketVersioningResponse.builder().build());
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(invocation -> list(invocation.getArgument(0)));
        when(client.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
            .thenAnswer(invocation -> new ListObjectsV2Iterable(client, invocation.getArgument(0)));
        return new S3ObjectStorage(client, mock(S3Presigner.class), "modl", "https://cdn.example.com/modl", Clock.systemUTC(),
            new OperatorNotice());
    }

    private PutObjectResponse put(PutObjectRequest request, RequestBody body) throws IOException {
        try (InputStream content = body.contentStreamProvider().newStream()) {
            if (objects.putIfAbsent(request.key(), content.readAllBytes()) != null) {
                throw refusal(PRECONDITION_FAILED);
            }
        }
        return PutObjectResponse.builder().build();
    }

    private HeadObjectResponse head(HeadObjectRequest request) {
        return HeadObjectResponse.builder()
            .contentLength((long) content(request.key()).length)
            .contentType("text/plain")
            .lastModified(Instant.EPOCH)
            .build();
    }

    private ResponseBytes<GetObjectResponse> bytes(GetObjectRequest request) {
        return ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), content(request.key()));
    }

    private DeleteObjectsResponse delete(DeleteObjectsRequest request) {
        request.delete().objects().forEach(object -> objects.remove(object.key()));
        return DeleteObjectsResponse.builder().build();
    }

    private ListObjectsV2Response list(ListObjectsV2Request request) {
        List<S3Object> listed = objects.entrySet().stream()
            .filter(object -> object.getKey().startsWith(request.prefix()))
            .map(object -> S3Object.builder()
                .key(object.getKey())
                .size((long) object.getValue().length)
                .lastModified(Instant.EPOCH)
                .build())
            .toList();
        return ListObjectsV2Response.builder().contents(listed).isTruncated(false).build();
    }

    private byte[] content(String key) {
        byte[] content = objects.get(key);
        if (content == null) {
            throw refusal(NOT_FOUND);
        }
        return content;
    }

    private static AwsServiceException refusal(int status) {
        return S3Exception.builder().statusCode(status).message("refused").build();
    }
}
