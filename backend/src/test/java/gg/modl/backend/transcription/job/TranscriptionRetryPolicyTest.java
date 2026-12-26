package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiCallFailure;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.transcription.job.TranscriptionRetryPolicy.Retry;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class TranscriptionRetryPolicyTest {
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final Set<AiFailureKind> OWNER_HAS_TO_ACT = EnumSet.of(AiFailureKind.AUTH, AiFailureKind.PERMISSION,
        AiFailureKind.QUOTA, AiFailureKind.MODEL_NOT_FOUND, AiFailureKind.BLOCKED_ADDRESS);
    private static final Set<AiFailureKind> AWAY = EnumSet.of(AiFailureKind.CONNECT, AiFailureKind.TLS, AiFailureKind.RATE_LIMITED,
        AiFailureKind.BUSY);
    private static final Set<AiFailureKind> COUNTED = EnumSet.of(AiFailureKind.TIMEOUT, AiFailureKind.REDIRECT,
        AiFailureKind.INVALID_RESPONSE, AiFailureKind.PROVIDER_ERROR);

    @ParameterizedTest
    @EnumSource(AiFailureKind.class)
    void everyFailureOfAFreshJobHasOneAnswer(AiFailureKind kind) {
        Optional<Retry> retry = TranscriptionRetryPolicy.retry(AiCallFailure.of(kind), job(1, Duration.ZERO), NOW);

        if (OWNER_HAS_TO_ACT.contains(kind)) {
            assertThat(retry).contains(new Retry(false, Duration.ofMinutes(5)));
        } else if (AWAY.contains(kind)) {
            assertThat(retry).contains(new Retry(false, Duration.ofMinutes(1)));
        } else if (COUNTED.contains(kind)) {
            assertThat(retry).contains(new Retry(true, Duration.ofMinutes(1)));
        } else {
            assertThat(retry).isEmpty();
        }
    }

    @Test
    void theOwnerIsWaitedForWithoutAnEnd() {
        assertThat(TranscriptionRetryPolicy.retry(AiCallFailure.of(AiFailureKind.AUTH), job(3, Duration.ofDays(30)), NOW))
            .contains(new Retry(false, Duration.ofMinutes(5)));
    }

    @ParameterizedTest
    @ValueSource(ints = {502, 503, 504, 529})
    void aGatewayThatReportsAnOutageMeansTheProviderIsAway(int status) {
        assertThat(TranscriptionRetryPolicy.retry(AiCallFailure.of(AiFailureKind.PROVIDER_ERROR).withStatus(status),
            job(3, Duration.ZERO), NOW)).contains(new Retry(false, Duration.ofMinutes(1)));
    }

    @Test
    void anErrorTheClipMayHaveCausedUsesAttemptsAndWaitsLongerAfterTheFirst() {
        AiCallFailure failure = AiCallFailure.of(AiFailureKind.PROVIDER_ERROR).withStatus(500);

        assertThat(TranscriptionRetryPolicy.retry(failure, job(1, Duration.ZERO), NOW)).contains(new Retry(true, Duration.ofMinutes(1)));
        assertThat(TranscriptionRetryPolicy.retry(failure, job(2, Duration.ZERO), NOW)).contains(new Retry(true, Duration.ofMinutes(15)));
    }

    @Test
    void theWaitForAnAwayProviderGrowsWithTheAgeOfTheJobUpToFiveMinutes() {
        assertThat(delayAtAge(Duration.ofSeconds(10))).isEqualTo(Duration.ofMinutes(1));
        assertThat(delayAtAge(Duration.ofMinutes(3))).isEqualTo(Duration.ofMinutes(3));
        assertThat(delayAtAge(Duration.ofHours(5))).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void theWaitTheProviderAsksForIsKeptWithinAMinuteAndAnHour() {
        assertThat(delayAskedFor(Duration.ofSeconds(5))).isEqualTo(Duration.ofMinutes(1));
        assertThat(delayAskedFor(Duration.ofSeconds(120))).isEqualTo(Duration.ofSeconds(120));
        assertThat(delayAskedFor(Duration.ofHours(6))).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void afterADayAnAwayProviderUsesAttemptsToo() {
        AiCallFailure failure = AiCallFailure.of(AiFailureKind.CONNECT);

        assertThat(TranscriptionRetryPolicy.retry(failure, job(1, Duration.ofHours(24).minusMillis(1)), NOW))
            .contains(new Retry(false, Duration.ofMinutes(5)));
        assertThat(TranscriptionRetryPolicy.retry(failure, job(1, Duration.ofHours(24)), NOW))
            .contains(new Retry(true, Duration.ofMinutes(15)));
    }

    private static Duration delayAtAge(Duration age) {
        return TranscriptionRetryPolicy.retry(AiCallFailure.of(AiFailureKind.CONNECT), job(1, age), NOW).orElseThrow().delay();
    }

    private static Duration delayAskedFor(Duration retryAfter) {
        AiCallFailure limited = new AiCallFailure(AiFailureKind.RATE_LIMITED, true, retryAfter, 429, null);
        return TranscriptionRetryPolicy.retry(limited, job(1, Duration.ofMinutes(3)), NOW).orElseThrow().delay();
    }

    private static TranscriptionJob job(int attempts, Duration age) {
        return TranscriptionJobs.queued("job", "clip", 0, TranscriptionLane.REPORT, TranscriptionRequester.REPORT, null, false,
            NOW.minus(age)).toBuilder().attempts(attempts).status(TranscriptionJobStatus.RUNNING).build();
    }
}
