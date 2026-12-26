package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AiCircuitBreakerTest {
    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private final AiCircuitBreaker breaker = new AiCircuitBreaker();

    @Test
    void anAuthenticationFailureOpensTheBreakerAtOnce() {
        assertThat(breaker.recordFailure(AiFailureKind.AUTH, NOW)).isTrue();

        assertThat(allows(NOW.plus(AiCircuitBreaker.HARD_PAUSE).minusSeconds(1))).isFalse();
        assertThat(breaker.pausedUntil(NOW)).isEqualTo(NOW.plus(AiCircuitBreaker.HARD_PAUSE));
    }

    @Test
    void fiveCountedFailuresInARowPauseBriefly() {
        for (int failure = 1; failure < AiCircuitBreaker.SOFT_THRESHOLD; failure++) {
            assertThat(breaker.recordFailure(AiFailureKind.CONNECT, NOW)).isFalse();
        }

        assertThat(breaker.recordFailure(AiFailureKind.CONNECT, NOW)).isTrue();
        assertThat(breaker.pausedUntil(NOW)).isEqualTo(NOW.plus(AiCircuitBreaker.SOFT_PAUSE));
    }

    @Test
    void contentFailuresAndLocalSkipsNeverMoveTheBreaker() {
        for (int failure = 0; failure < 10; failure++) {
            breaker.recordFailure(AiFailureKind.INVALID_RESPONSE, NOW);
            breaker.recordFailure(AiFailureKind.BUSY, NOW);
            breaker.recordFailure(AiFailureKind.REPORTER_LIMIT, NOW);
        }

        assertThat(allows(NOW)).isTrue();
    }

    @Test
    void afterThePauseExactlyOneHalfOpenAttemptIsAdmitted() {
        breaker.recordFailure(AiFailureKind.QUOTA, NOW);
        Instant later = NOW.plus(AiCircuitBreaker.HARD_PAUSE).plusSeconds(1);

        assertThat(allows(later)).isTrue();
        assertThat(allows(later)).isFalse();

        breaker.recordSuccess();
        assertThat(allows(later)).isTrue();
        assertThat(breaker.pausedUntil(later)).isNull();
    }

    @Test
    void aFailedHalfOpenAttemptPausesAgain() {
        breaker.recordFailure(AiFailureKind.AUTH, NOW);
        Instant later = NOW.plus(AiCircuitBreaker.HARD_PAUSE).plusSeconds(1);
        allows(later);

        breaker.recordFailure(AiFailureKind.TIMEOUT, later);

        assertThat(allows(later.plusSeconds(1))).isFalse();
    }

    @Test
    void resetClosesTheBreaker() {
        breaker.recordFailure(AiFailureKind.AUTH, NOW);

        breaker.reset();

        assertThat(allows(NOW)).isTrue();
    }

    @Test
    void aClosedBreakerLetsCallsThroughWithoutAProbe() {
        assertThat(breaker.admit(NOW)).contains(AiCircuitBreaker.Pass.THROUGH);
    }

    @Test
    void aReleasedProbeWithoutAnOutcomeLetsTheNextCallProbeAtOnce() {
        breaker.recordFailure(AiFailureKind.QUOTA, NOW);
        Instant later = NOW.plus(AiCircuitBreaker.HARD_PAUSE).plusSeconds(1);
        AiCircuitBreaker.Pass probe = breaker.admit(later).orElseThrow();
        assertThat(allows(later)).isFalse();

        breaker.release(probe);

        assertThat(breaker.admit(later.plusSeconds(1)))
            .hasValueSatisfying(pass -> assertThat(pass.probeStartedAt()).isEqualTo(later.plusSeconds(1)));
    }

    @Test
    void releasingAStaleProbeLeavesTheCurrentProbeInPlace() {
        breaker.recordFailure(AiFailureKind.QUOTA, NOW);
        Instant later = NOW.plus(AiCircuitBreaker.HARD_PAUSE).plusSeconds(1);
        AiCircuitBreaker.Pass stale = breaker.admit(later).orElseThrow();
        Instant afterExpiry = later.plus(AiCircuitBreaker.PROBE_LIFETIME);
        assertThat(allows(afterExpiry)).isTrue();

        breaker.release(stale);

        assertThat(allows(afterExpiry.plusSeconds(1))).isFalse();
    }

    @Test
    void releasingAPassAfterItsOutcomeChangesNothing() {
        breaker.recordFailure(AiFailureKind.AUTH, NOW);
        Instant later = NOW.plus(AiCircuitBreaker.HARD_PAUSE).plusSeconds(1);
        AiCircuitBreaker.Pass probe = breaker.admit(later).orElseThrow();
        breaker.recordFailure(AiFailureKind.TIMEOUT, later);

        breaker.release(probe);

        assertThat(allows(later.plusSeconds(1))).isFalse();
    }

    private boolean allows(Instant now) {
        return breaker.admit(now).isPresent();
    }
}
