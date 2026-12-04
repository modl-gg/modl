package gg.modl.backend.storage.s3;

import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.storage.StorageUnreachableException;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

final class S3Errors {
    private static final int NOT_FOUND_STATUS = 404;
    private static final String NO_SUCH_BUCKET_CODE = "NoSuchBucket";
    private static final String UNREACHABLE = "The S3 endpoint could not be reached: ";

    private S3Errors() {
    }

    static boolean isMissingBucket(S3Exception exception) {
        return exception instanceof NoSuchBucketException
            || (exception.statusCode() == NOT_FOUND_STATUS && NO_SUCH_BUCKET_CODE.equals(errorCode(exception)));
    }

    static String errorCode(S3Exception exception) {
        return exception.awsErrorDetails() == null ? "" : String.valueOf(exception.awsErrorDetails().errorCode());
    }

    static StorageUnreachableException unreachable(SdkClientException failure) {
        return new StorageUnreachableException(UNREACHABLE + transportProblem(failure), failure);
    }

    private static String transportProblem(SdkClientException failure) {
        List<Throwable> chain = causeChain(failure);
        for (Throwable cause : chain) {
            if (cause instanceof ApiCallTimeoutException || cause instanceof ApiCallAttemptTimeoutException) {
                return "it did not answer in time";
            }
            if (cause instanceof UnknownHostException) {
                return cause.getMessage() == null ? "unknown host" : "unknown host " + cause.getMessage();
            }
        }
        for (Throwable cause : chain) {
            if (cause instanceof IOException && cause.getMessage() != null && !cause.getMessage().isBlank()) {
                return cause.getMessage();
            }
        }
        return FailureDescriptions.describe(failure);
    }

    private static List<Throwable> causeChain(Throwable failure) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Throwable> chain = new ArrayList<>();
        for (Throwable current = failure; current != null && visited.add(current); current = current.getCause()) {
            chain.add(current);
        }
        return chain;
    }
}
