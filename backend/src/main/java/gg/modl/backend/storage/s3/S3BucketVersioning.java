package gg.modl.backend.storage.s3;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
    private static final int READ_ATTEMPTS = 2;
    static final Duration DENIED_RECHECK = Duration.ofHours(1);

    private final S3Client client;
    private final String bucket;
    private final Clock clock;
    private final AtomicReference<@Nullable Known> known = new AtomicReference<>();

    S3BucketVersioning(S3Client client, String bucket, Clock clock) {
        this.client = client;
        this.bucket = bucket;
        this.clock = clock;
    }

    State state() {
        for (int attempt = 1; ; attempt++) {
            try {
                return read();
            } catch (SdkException e) {
                log.debug("Could not read the versioning state of bucket {} (attempt {})", bucket, attempt, e);
                if (attempt >= READ_ATTEMPTS) {
                    return State.UNAVAILABLE;
                }
            }
        }
    }

    State read() {
        Known cached = known.get();
        if (cached != null && cached.validAt(clock.instant())) {
            return cached.state();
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
                known.set(new Known(State.DENIED, clock.instant().plus(DENIED_RECHECK)));
                return State.DENIED;
            }
            throw e;
        }
    }

    private State remember(State state) {
        known.set(new Known(state, null));
        return state;
    }

    private static boolean isAccessDenied(S3Exception exception) {
        return exception.statusCode() == FORBIDDEN_STATUS || ACCESS_DENIED_CODE.equals(S3Errors.errorCode(exception));
    }

    private static boolean isNotImplemented(S3Exception exception) {
        return exception.statusCode() == NOT_IMPLEMENTED_STATUS || NOT_IMPLEMENTED_CODE.equals(S3Errors.errorCode(exception));
    }

    private record Known(State state, @Nullable Instant recheckAt) {
        boolean validAt(Instant now) {
            return recheckAt == null || now.isBefore(recheckAt);
        }
    }

    enum State {
        VERSIONED,
        UNVERSIONED,
        DENIED,
        UNAVAILABLE
    }
}
