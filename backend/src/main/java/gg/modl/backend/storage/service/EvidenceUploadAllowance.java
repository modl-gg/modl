package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EvidenceUploadAllowance {
    public static final String LIMIT_CODE = "EVIDENCE_UPLOAD_LIMIT";
    static final int UPLOADS_PER_TOKEN = 2 * RequestValidationLimits.EVIDENCE_MAX_ITEMS;
    private static final BucketSpec TOKEN_UPLOADS =
        new BucketSpec("EVIDENCE_TOKEN_UPLOADS", UPLOADS_PER_TOKEN, EvidenceUploadTokenService.TOKEN_TTL);
    private static final String LIMIT_MESSAGE = "This upload link has reached its upload limit; ask for a new link";

    private final BucketPool bucketPool;

    public <T> T grant(EvidenceUploadTokenService.UploadToken token, Supplier<T> upload) {
        Bucket uploads = bucketPool.resolveBucket(TOKEN_UPLOADS, DigestUtils.sha256Hex(token.token()));
        ConsumptionProbe probe = uploads.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            throw new TooManyRequestsException(LIMIT_MESSAGE, LIMIT_CODE, Duration.ofNanos(probe.getNanosToWaitForRefill()));
        }
        try {
            return upload.get();
        } catch (RuntimeException refused) {
            uploads.addTokens(1);
            throw refused;
        }
    }
}
