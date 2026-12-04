package gg.modl.backend.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AiConcurrencyLimiterTest {
    private final AiConcurrencyLimiter limiter = new AiConcurrencyLimiter();

    @Test
    void callsBeyondTheLimitWaitForASlot() throws Exception {
        AiConcurrencyLimiter.Permit first = limiter.acquire(1).orElseThrow();
        CompletableFuture<Optional<AiConcurrencyLimiter.Permit>> waiting =
            CompletableFuture.supplyAsync(() -> limiter.acquire(1, Duration.ofSeconds(10)));
        Thread.sleep(100);
        assertThat(waiting).isNotDone();

        first.close();

        assertThat(waiting.get(5, TimeUnit.SECONDS)).isPresent();
    }

    @Test
    void aWaitThatTimesOutIsBusy() {
        AiConcurrencyLimiter.Permit held = limiter.acquire(1).orElseThrow();

        assertThat(limiter.acquire(1, Duration.ofMillis(50))).isEmpty();
        held.close();
    }

    @Test
    void raisingTheLimitAdmitsMoreCallsAndClosingTwiceReleasesOnce() {
        AiConcurrencyLimiter.Permit first = limiter.acquire(1).orElseThrow();
        AiConcurrencyLimiter.Permit second = limiter.acquire(2, Duration.ZERO).orElseThrow();
        assertThat(limiter.active()).isEqualTo(2);

        first.close();
        first.close();
        assertThat(limiter.active()).isEqualTo(1);
        second.close();
    }

    @Test
    void theQueueIsCapped() throws Exception {
        AiConcurrencyLimiter.Permit held = limiter.acquire(1).orElseThrow();
        List<CompletableFuture<Boolean>> queued = new ArrayList<>();
        for (int caller = 0; caller < AiConcurrencyLimiter.MAX_WAITING; caller++) {
            queued.add(CompletableFuture.supplyAsync(this::acquireAndRelease, runnable -> Thread.ofVirtual().start(runnable)));
        }
        awaitWaiting(AiConcurrencyLimiter.MAX_WAITING);

        long started = System.nanoTime();
        Optional<AiConcurrencyLimiter.Permit> refused = limiter.acquire(1, Duration.ofSeconds(30));
        Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

        assertThat(refused).isEmpty();
        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));

        held.close();
        for (CompletableFuture<Boolean> call : queued) {
            assertThat(call.get(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private boolean acquireAndRelease() {
        Optional<AiConcurrencyLimiter.Permit> permit = limiter.acquire(1, Duration.ofSeconds(30));
        permit.ifPresent(AiConcurrencyLimiter.Permit::close);
        return permit.isPresent();
    }

    private void awaitWaiting(int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (limiter.waiting() != expected) {
            assertThat(System.nanoTime()).as("queued callers").isLessThan(deadline);
            Thread.sleep(10);
        }
    }
}
