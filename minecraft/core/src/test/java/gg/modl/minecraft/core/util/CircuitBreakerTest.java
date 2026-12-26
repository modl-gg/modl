package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void ofManyThreadsAskingAtOnceExactlyOneGetsTheProbe() throws Exception {
        int threads = 16;
        ExecutorService callers = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 0; round < 200; round++) {
                CircuitBreaker breaker = breaker(Duration.ZERO);
                breaker.recordFailure();
                CyclicBarrier start = new CyclicBarrier(threads);
                List<Future<Boolean>> answers = new ArrayList<>();
                for (int caller = 0; caller < threads; caller++) {
                    answers.add(callers.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        return breaker.allowRequest();
                    }));
                }
                int probes = 0;
                for (Future<Boolean> answer : answers) if (answer.get(5, TimeUnit.SECONDS)) probes++;
                assertEquals(1, probes);
            }
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    void aProbeGivenBackWhileAnOlderRequestFailsLeavesTheBreakerAbleToProbeAgain() throws Exception {
        ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 2_000; round++) {
                CircuitBreaker breaker = halfOpenBreakerWithClaimedProbe();
                CyclicBarrier start = new CyclicBarrier(2);
                Future<?> olderRequest = callers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    breaker.recordFailure();
                    return null;
                });
                Future<?> probe = callers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    breaker.releaseProbe();
                    return null;
                });
                olderRequest.get(5, TimeUnit.SECONDS);
                probe.get(5, TimeUnit.SECONDS);

                assertTrue(breaker.allowRequest());
                assertFalse(breaker.allowRequest());
            }
        } finally {
            callers.shutdownNow();
        }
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
