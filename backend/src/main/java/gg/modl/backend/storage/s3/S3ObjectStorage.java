package gg.modl.backend.storage.s3;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.StoredObjectExistsException;
import gg.modl.backend.storage.UploadTarget;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import software.amazon.awssdk.awscore.retry.AwsRetryStrategy;
import software.amazon.awssdk.core.SdkPlugin;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Slf4j
public class S3ObjectStorage implements ObjectStorage, AutoCloseable {
    private static final int PRECONDITION_FAILED_STATUS = 412;
    private static final int DELETE_BATCH_SIZE = 1000;
    private static final Duration DOWNLOAD_VALIDITY = Duration.ofMinutes(5);
    private static final String MARKER_CONTENT_TYPE = "text/plain";
    static final SdkPlugin SINGLE_ATTEMPT = configuration -> configuration.overrideConfiguration(
        override -> override.retryStrategy(AwsRetryStrategy.doNotRetry()));

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;
    private final String publicBaseUrl;
    private final Clock clock;
    private final OperatorNotice notice;
    private final S3BucketVersioning versioning;
    private final AtomicBoolean deniedVersioningAnnounced = new AtomicBoolean();

    public S3ObjectStorage(S3Client client, S3Presigner presigner, String bucket, String publicBaseUrl, Clock clock,
                           OperatorNotice notice) {
        this.client = client;
        this.presigner = presigner;
        this.bucket = bucket;
        this.publicBaseUrl = publicBaseUrl;
        this.clock = clock;
        this.notice = notice;
        this.versioning = new S3BucketVersioning(client, bucket, clock);
    }

    S3BucketVersioning.State readVersioningState() {
        return versioning.read();
    }

    @Override
    public UploadTarget presignUpload(String key, String contentType, long contentLength) {
        PresignedPutObjectRequest presigned = presigner.presignPutObject(PutObjectPresignRequest.builder()
            .signatureDuration(UploadTarget.VALIDITY)
            .putObjectRequest(S3Requests.createOnly(bucket, key, contentType, contentLength))
            .build());
        return new UploadTarget(
            presigned.url().toString(),
            presigned.httpRequest().method().name(),
            S3Requests.clientUploadHeaders(presigned.signedHeaders()),
            clock.instant().plus(UploadTarget.VALIDITY)
        );
    }

    @Override
    public String publicUrl(String key) {
        return publicBaseUrl + "/" + key;
    }

    @Override
    public ServedObject serve(String key) {
        return new ServedObject.Redirect(publicUrl(key));
    }

    @Override
    public ServedObject serveDownload(String key, String fileName) {
        GetObjectRequest request = GetObjectRequest.builder()
            .bucket(bucket)
            .key(key)
            .responseContentDisposition(ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
            .responseContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE)
            .build();
        return new ServedObject.Redirect(presigner.presignGetObject(GetObjectPresignRequest.builder()
            .signatureDuration(DOWNLOAD_VALIDITY)
            .getObjectRequest(request)
            .build()).url().toString());
    }

    @Override
    public Optional<String> keyFromPublicUrl(String url) {
        if (url == null) {
            return Optional.empty();
        }
        String prefix = publicBaseUrl + "/";
        if (!url.startsWith(prefix)) {
            return Optional.empty();
        }
        try {
            String key = URI.create(url).getPath().substring(URI.create(prefix).getPath().length());
            return key.isEmpty() ? Optional.empty() : Optional.of(key);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            return Optional.empty();
        }
    }

    @Override
    public String publicBaseUrl() {
        return publicBaseUrl;
    }

    @Override
    public boolean exists(String key) {
        return stat(key).isPresent();
    }

    @Override
    public Optional<StoredObject> stat(String key) {
        try {
            HeadObjectResponse head = client.headObject(HeadObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .overrideConfiguration(S3Requests.STAT)
                .build());
            return Optional.of(new StoredObject(key, head.contentLength(), head.contentType(), head.lastModified()));
        } catch (SdkException e) {
            if (S3Errors.isMissingObject(e)) {
                return Optional.empty();
            }
            throw S3Errors.translated(e);
        }
    }

    @Override
    public InputStream read(String key) {
        try {
            return client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (SdkException e) {
            if (S3Errors.isMissingObject(e)) {
                throw new ResourceNotFoundException("Object not found", e);
            }
            throw S3Errors.translated(e);
        }
    }

    @Override
    public void write(String key, InputStream data, long contentLength, String contentType) {
        PutObjectRequest request = S3Requests.createOnly(bucket, key, contentType, contentLength).toBuilder()
            .overrideConfiguration(override -> override.addPlugin(SINGLE_ATTEMPT))
            .build();
        try {
            client.putObject(request, RequestBody.fromInputStream(data, contentLength));
        } catch (SdkException e) {
            if (isAlreadyPresent(e)) {
                throw new StoredObjectExistsException();
            }
            throw S3Errors.translated(e);
        }
    }

    @Override
    public Set<String> deleteAll(Collection<String> keys) {
        List<String> distinctKeys = List.copyOf(new LinkedHashSet<>(keys));
        Set<String> failed = new LinkedHashSet<>();
        if (distinctKeys.isEmpty()) {
            return failed;
        }
        for (int start = 0; start < distinctKeys.size(); start += DELETE_BATCH_SIZE) {
            List<String> batch = distinctKeys.subList(start, Math.min(start + DELETE_BATCH_SIZE, distinctKeys.size()));
            failed.addAll(deleteIdentifiers(batch.stream().map(key -> ObjectIdentifier.builder().key(key).build()).toList()));
        }
        S3BucketVersioning.State versions = versioning.state();
        if (versions == S3BucketVersioning.State.DENIED && deniedVersioningAnnounced.compareAndSet(false, true)) {
            notice.publish("modl cannot read the versioning state of the S3 bucket {}; deleted files may remain as old versions."
                + " Allow s3:GetBucketVersioning for the modl keys.", bucket);
        }
        if (versions == S3BucketVersioning.State.UNAVAILABLE) {
            return new LinkedHashSet<>(distinctKeys);
        }
        if (versions == S3BucketVersioning.State.VERSIONED) {
            failed.addAll(purgeVersions(distinctKeys.stream().filter(key -> !failed.contains(key)).toList()));
        }
        return failed;
    }

    @Override
    public Stream<ListedObject> list(String prefix) {
        ListObjectsV2Request request = ListObjectsV2Request.builder()
            .bucket(bucket)
            .prefix(prefix)
            .overrideConfiguration(S3Requests.METADATA)
            .build();
        Optional<Iterator<S3Object>> listed = startedListing(request);
        if (listed.isEmpty()) {
            return Stream.empty();
        }
        Iterator<S3Object> objects = new ReachableIterator<>(listed.get());
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(objects, Spliterator.ORDERED | Spliterator.NONNULL), false)
            .filter(object -> !OwnershipMarker.isMarkerKey(object.key()))
            .map(object -> new ListedObject(object.key(), object.size(), object.lastModified()));
    }

    @Override
    public boolean hasCapacityFor(long bytes) {
        return true;
    }

    @Override
    public Optional<String> readOwnershipMarker(String namespace) {
        try {
            return Optional.of(client.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(bucket)
                .key(OwnershipMarker.key(namespace))
                .overrideConfiguration(S3Requests.METADATA)
                .build()).asString(StandardCharsets.UTF_8).trim());
        } catch (SdkException e) {
            if (S3Errors.isMissingObject(e)) {
                return Optional.empty();
            }
            throw S3Errors.translated(e);
        }
    }

    @Override
    public boolean createOwnershipMarker(String namespace, String owner) {
        byte[] content = owner.getBytes(StandardCharsets.UTF_8);
        PutObjectRequest request = S3Requests.createOnly(bucket, OwnershipMarker.key(namespace), MARKER_CONTENT_TYPE, content.length)
            .toBuilder()
            .overrideConfiguration(S3Requests.METADATA)
            .build();
        try {
            client.putObject(request, RequestBody.fromBytes(content));
            return true;
        } catch (SdkException e) {
            if (isAlreadyPresent(e)) {
                return false;
            }
            throw S3Errors.translated(e);
        }
    }

    @Override
    public void close() {
        presigner.close();
        client.close();
    }

    private Optional<Iterator<S3Object>> startedListing(ListObjectsV2Request request) {
        try {
            Iterator<S3Object> objects = client.listObjectsV2Paginator(request).contents().iterator();
            return objects.hasNext() ? Optional.of(objects) : Optional.empty();
        } catch (SdkException e) {
            if (isMissingBucket(e)) {
                return Optional.empty();
            }
            throw S3Errors.translated(e);
        }
    }

    private Set<String> deleteIdentifiers(List<ObjectIdentifier> identifiers) {
        Set<String> failed = new LinkedHashSet<>();
        if (identifiers.isEmpty()) {
            return failed;
        }
        try {
            DeleteObjectsResponse response = client.deleteObjects(DeleteObjectsRequest.builder()
                .bucket(bucket)
                .delete(Delete.builder().objects(identifiers).quiet(true).build())
                .overrideConfiguration(S3Requests.BATCH)
                .build());
            if (response.hasErrors()) {
                log.warn("Failed to delete one or more stored objects: {}", describe(response.errors()));
                response.errors().forEach(error -> failed.add(error.key()));
            }
        } catch (SdkException e) {
            if (isMissingBucket(e)) {
                return failed;
            }
            requireAnswered(e);
            log.warn("Failed to delete a batch of {} stored object(s)", identifiers.size(), e);
            identifiers.forEach(identifier -> failed.add(identifier.key()));
        }
        return failed;
    }

    private Set<String> purgeVersions(List<String> keys) {
        Set<String> failed = new LinkedHashSet<>();
        List<ObjectIdentifier> versions = new ArrayList<>();
        for (String key : keys) {
            try {
                versions.addAll(allVersions(key));
            } catch (SdkException e) {
                requireAnswered(e);
                log.warn("Failed to list the stored versions of {}", key, e);
                failed.add(key);
            }
        }
        for (int start = 0; start < versions.size(); start += DELETE_BATCH_SIZE) {
            failed.addAll(deleteIdentifiers(versions.subList(start, Math.min(start + DELETE_BATCH_SIZE, versions.size()))));
        }
        return failed;
    }

    private List<ObjectIdentifier> allVersions(String key) {
        List<ObjectIdentifier> identifiers = new ArrayList<>();
        String keyMarker = null;
        String versionIdMarker = null;
        ListObjectVersionsResponse response;
        do {
            response = client.listObjectVersions(ListObjectVersionsRequest.builder()
                .bucket(bucket)
                .prefix(key)
                .keyMarker(keyMarker)
                .versionIdMarker(versionIdMarker)
                .overrideConfiguration(S3Requests.BATCH)
                .build());
            for (ObjectVersion version : response.versions()) {
                if (version.key().equals(key)) {
                    identifiers.add(ObjectIdentifier.builder().key(key).versionId(version.versionId()).build());
                }
            }
            for (DeleteMarkerEntry marker : response.deleteMarkers()) {
                if (marker.key().equals(key)) {
                    identifiers.add(ObjectIdentifier.builder().key(key).versionId(marker.versionId()).build());
                }
            }
            keyMarker = response.nextKeyMarker();
            versionIdMarker = response.nextVersionIdMarker();
        } while (Boolean.TRUE.equals(response.isTruncated()));
        return identifiers;
    }

    private static boolean isAlreadyPresent(SdkException failure) {
        return failure instanceof S3Exception refused && refused.statusCode() == PRECONDITION_FAILED_STATUS;
    }

    private static boolean isMissingBucket(SdkException failure) {
        return failure instanceof S3Exception refused && S3Errors.isMissingBucket(refused);
    }

    private static void requireAnswered(SdkException failure) {
        if (S3Errors.translated(failure) instanceof StorageUnreachableException unreachable) {
            throw unreachable;
        }
    }

    private static String describe(List<S3Error> errors) {
        return errors.stream().map(error -> error.key() + ":" + error.code()).collect(Collectors.joining(", "));
    }

    private record ReachableIterator<T>(Iterator<T> listed) implements Iterator<T> {
        @Override
        public boolean hasNext() {
            try {
                return listed.hasNext();
            } catch (SdkException e) {
                throw S3Errors.translated(e);
            }
        }

        @Override
        public T next() {
            try {
                return listed.next();
            } catch (SdkException e) {
                throw S3Errors.translated(e);
            }
        }
    }
}
