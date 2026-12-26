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
    private static final int FIRST_CLIENT_ERROR_STATUS = 400;
    private static final int FIRST_SERVER_ERROR_STATUS = 500;
    private static final int FORBIDDEN_STATUS = 403;
    private static final String ACCESS_DENIED_CODE = "AccessDenied";
    private static final int READ_ATTEMPTS = 2;
    static final Duration RECHECK = Duration.ofHours(1);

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
            BucketVersioningStatus status = client.getBucketVersioning(GetBucketVersioningRequest.builder()
                .bucket(bucket)
                .overrideConfiguration(S3Requests.METADATA)
                .build()).status();
            boolean versioned = status == BucketVersioningStatus.ENABLED || status == BucketVersioningStatus.SUSPENDED;
            return versioned ? remember(State.VERSIONED, null) : rememberUntilRecheck(State.UNVERSIONED);
        } catch (S3Exception e) {
            if (S3Errors.isMissingBucket(e)) {
                return State.UNVERSIONED;
            }
            if (isAccessDenied(e)) {
                return rememberUntilRecheck(State.DENIED);
            }
            if (hasNoVersioning(e)) {
                return rememberUntilRecheck(State.UNVERSIONED);
            }
            throw e;
        }
    }

    private State rememberUntilRecheck(State state) {
        return remember(state, clock.instant().plus(RECHECK));
    }

    private State remember(State state, @Nullable Instant recheckAt) {
        known.set(new Known(state, recheckAt));
        return state;
    }

    private static boolean isAccessDenied(S3Exception exception) {
        return exception.statusCode() == FORBIDDEN_STATUS || ACCESS_DENIED_CODE.equals(S3Errors.errorCode(exception));
    }

    private static boolean hasNoVersioning(S3Exception exception) {
        int status = exception.statusCode();
        boolean rejected = status >= FIRST_CLIENT_ERROR_STATUS && status < FIRST_SERVER_ERROR_STATUS
            && !S3Errors.isUnanswered(exception);
        return rejected || exception.statusCode() == NOT_IMPLEMENTED_STATUS || NOT_IMPLEMENTED_CODE.equals(S3Errors.errorCode(exception));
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
