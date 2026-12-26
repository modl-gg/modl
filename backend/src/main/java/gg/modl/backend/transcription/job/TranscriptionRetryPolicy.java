package gg.modl.backend.transcription.job;

import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class TranscriptionRetryPolicy {
    static final Duration OWNER_WAIT = Duration.ofMinutes(5);
    static final Duration MIN_WAIT = Duration.ofMinutes(1);
    static final Duration MAX_WAIT = Duration.ofMinutes(5);
    static final Duration MAX_REQUESTED_WAIT = Duration.ofHours(1);
    static final Duration LATER_ATTEMPT_WAIT = Duration.ofMinutes(15);
    static final Duration UNCOUNTED_FOR = Duration.ofHours(24);
    private static final Set<Integer> AWAY_STATUSES = Set.of(502, 503, 504, 529);

    private TranscriptionRetryPolicy() {
    }

    record Retry(boolean countAttempt, Duration delay) {
    }

    static Optional<Retry> retry(AiCallFailure failure, TranscriptionJob job, Instant now) {
        return switch (failure.kind()) {
            case AUTH, PERMISSION, QUOTA, MODEL_NOT_FOUND, BLOCKED_ADDRESS -> Optional.of(new Retry(false, OWNER_WAIT));
            case CONNECT, TLS, RATE_LIMITED, BUSY -> Optional.of(whileAway(failure.retryAfter(), job, now));
            case PROVIDER_ERROR -> Optional.of(away(failure.status()) ? whileAway(failure.retryAfter(), job, now) : counted(job));
            case TIMEOUT, REDIRECT, INVALID_RESPONSE -> Optional.of(counted(job));
            case INVALID_REQUEST, RESPONSE_TOO_LARGE, TRUNCATED, REFUSED, FILTERED, LIST_UNSUPPORTED, HOURLY_BUDGET, DAILY_BUDGET,
                 REPORTER_LIMIT -> Optional.empty();
        };
    }

    static boolean needsTheOwner(AiFailureKind kind) {
        return kind.breakerEffect() == AiFailureKind.BreakerEffect.OPEN_NOW;
    }

    private static boolean away(@Nullable Integer status) {
        return status != null && AWAY_STATUSES.contains(status);
    }

    private static Retry whileAway(@Nullable Duration retryAfter, TranscriptionJob job, Instant now) {
        Duration age = Duration.between(job.createdAt(), now);
        if (age.compareTo(UNCOUNTED_FOR) >= 0) {
            return new Retry(true, LATER_ATTEMPT_WAIT);
        }
        return new Retry(false, retryAfter == null ? within(age, MAX_WAIT) : within(retryAfter, MAX_REQUESTED_WAIT));
    }

    private static Retry counted(TranscriptionJob job) {
        return new Retry(true, job.attempts() <= 1 ? MIN_WAIT : LATER_ATTEMPT_WAIT);
    }

    private static Duration within(Duration wanted, Duration longest) {
        if (wanted.compareTo(MIN_WAIT) < 0) {
            return MIN_WAIT;
        }
        return wanted.compareTo(longest) > 0 ? longest : wanted;
    }
}
