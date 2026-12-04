package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircuitBreakerTest {
    private static final Duration LONG_WINDOW = Duration.ofMinutes(1);

    private final AtomicLong now = new AtomicLong(1_000_000_000L);

    private CircuitBreaker breaker(Duration openWindow) {
        return new CircuitBreaker(1, openWindow, now::get);
    }

    private CircuitBreaker halfOpenBreakerWithClaimedProbe() {
        CircuitBreaker breaker = breaker(Duration.ZERO);
        breaker.recordFailure();
        assertTrue(breaker.allowRequest());
        return breaker;
    }

    @Test
    void theStandardBreakerOpensAfterFiveFailuresAndProbesWithinTwoSeconds() {
        CircuitBreaker breaker = CircuitBreaker.standard(now::get);
        for (int failure = 0; failure < 5; failure++) {
            assertTrue(breaker.allowRequest());
            breaker.recordFailure();
        }
        assertFalse(breaker.allowRequest());

        now.addAndGet(Duration.ofSeconds(2).toNanos() - 1L);
        assertFalse(breaker.allowRequest());
        now.incrementAndGet();
        assertTrue(breaker.allowRequest());
        assertFalse(breaker.allowRequest());
    }

    @Test
    void aSuccessWhileOpenClosesTheBreakerAtOnce() {
        CircuitBreaker breaker = breaker(LONG_WINDOW);
        breaker.recordFailure();
        assertFalse(breaker.allowRequest());

        breaker.recordSuccess();
        assertTrue(breaker.allowRequest());
        assertTrue(breaker.allowRequest());
    }

    @Test
    void aFailedProbeWaitsOneMoreWindow() {
        CircuitBreaker breaker = breaker(LONG_WINDOW);
        breaker.recordFailure();
        now.addAndGet(LONG_WINDOW.toNanos());
        assertTrue(breaker.allowRequest());
        breaker.recordFailure();
        assertFalse(breaker.allowRequest());

        now.addAndGet(LONG_WINDOW.toNanos());
        assertTrue(breaker.allowRequest());
    }

    @Test
    void halfOpenAllowsExactlyOneProbe() {
        CircuitBreaker breaker = halfOpenBreakerWithClaimedProbe();
        assertFalse(breaker.allowRequest());
    }

    @Test
    void releaseProbeAfterRejectedSubmitAllowsALaterProbe() {
        CircuitBreaker breaker = halfOpenBreakerWithClaimedProbe();
        assertFalse(breaker.allowRequest());
        breaker.releaseProbe();
        assertTrue(breaker.allowRequest());
    }

    @Test
    void releaseProbeReopensWithFreshBackoff() {
        CircuitBreaker breaker = breaker(LONG_WINDOW);
        breaker.recordFailure();
        now.addAndGet(LONG_WINDOW.toNanos());
        assertTrue(breaker.allowRequest());
        breaker.releaseProbe();
        assertFalse(breaker.allowRequest());
    }

    @Test
    void releaseProbeOnClosedBreakerIsHarmless() {
        CircuitBreaker breaker = breaker(Duration.ZERO);
        breaker.releaseProbe();
        assertTrue(breaker.allowRequest());
        assertTrue(breaker.allowRequest());
    }

    @Test
    void successfulProbeClosesBreaker() {
        CircuitBreaker breaker = halfOpenBreakerWithClaimedProbe();
        breaker.recordSuccess();
        assertTrue(breaker.allowRequest());
        assertTrue(breaker.allowRequest());
    }

    @Test
    void failedProbeReopensAndReleasesToken() {
        CircuitBreaker breaker = halfOpenBreakerWithClaimedProbe();
        breaker.recordFailure();
        assertTrue(breaker.allowRequest());
        assertFalse(breaker.allowRequest());
    }
}
