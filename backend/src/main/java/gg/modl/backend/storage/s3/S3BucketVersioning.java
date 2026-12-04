package gg.modl.backend.storage.s3;

import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Slf4j
final class S3BucketVersioning {
    private static final int NOT_IMPLEMENTED_STATUS = 501;
    private static final String NOT_IMPLEMENTED_CODE = "NotImplemented";
    private static final int FORBIDDEN_STATUS = 403;
    private static final String ACCESS_DENIED_CODE = "AccessDenied";

    private final S3Client client;
    private final String bucket;
    private final AtomicReference<@Nullable State> known = new AtomicReference<>();

    S3BucketVersioning(S3Client client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    State state() {
        try {
            return read();
        } catch (SdkException e) {
            log.debug("Could not read the versioning state of bucket {}", bucket, e);
            return State.UNAVAILABLE;
        }
    }

    State read() {
        State cached = known.get();
        if (cached != null) {
            return cached;
        }
        try {
            BucketVersioningStatus status = client.getBucketVersioning(GetBucketVersioningRequest.builder().bucket(bucket).build()).status();
            boolean versioned = status == BucketVersioningStatus.ENABLED || status == BucketVersioningStatus.SUSPENDED;
            return remember(versioned ? State.VERSIONED : State.UNVERSIONED);
        } catch (S3Exception e) {
            if (isNotImplemented(e)) {
                return remember(State.UNVERSIONED);
            }
            if (S3Errors.isMissingBucket(e)) {
                return State.UNVERSIONED;
            }
            if (isAccessDenied(e)) {
                return State.DENIED;
            }
            throw e;
        }
    }

    private State remember(State state) {
        known.compareAndSet(null, state);
        return state;
    }

    private static boolean isAccessDenied(S3Exception exception) {
        return exception.statusCode() == FORBIDDEN_STATUS || ACCESS_DENIED_CODE.equals(S3Errors.errorCode(exception));
    }

    private static boolean isNotImplemented(S3Exception exception) {
        return exception.statusCode() == NOT_IMPLEMENTED_STATUS || NOT_IMPLEMENTED_CODE.equals(S3Errors.errorCode(exception));
    }

    enum State {
        VERSIONED,
        UNVERSIONED,
        DENIED,
        UNAVAILABLE
    }
}
