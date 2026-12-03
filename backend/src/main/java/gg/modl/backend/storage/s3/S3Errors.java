package gg.modl.backend.storage.s3;

import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

final class S3Errors {
    private static final int NOT_FOUND_STATUS = 404;
    private static final String NO_SUCH_BUCKET_CODE = "NoSuchBucket";

    private S3Errors() {
    }

    static boolean isMissingBucket(S3Exception exception) {
        return exception instanceof NoSuchBucketException
            || (exception.statusCode() == NOT_FOUND_STATUS && NO_SUCH_BUCKET_CODE.equals(errorCode(exception)));
    }

    static String errorCode(S3Exception exception) {
        return exception.awsErrorDetails() == null ? "" : String.valueOf(exception.awsErrorDetails().errorCode());
    }
}
