package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AdaptiveConcurrencyTest {
    private final AdaptiveConcurrency limiter = new AdaptiveConcurrency();

    @Test
    void callsBeyondTheLimitWaitForASlot() throws Exception {
        AdaptiveConcurrency.Permit first = limiter.tryAcquire(1).orElseThrow();
        CompletableFuture<Optional<AdaptiveConcurrency.Permit>> waiting =
            CompletableFuture.supplyAsync(() -> limiter.acquire(1, Duration.ofSeconds(10)));
        Thread.sleep(100);
        assertThat(waiting).isNotDone();

        first.close();

        assertThat(waiting.get(5, TimeUnit.SECONDS)).isPresent();
    }

    @Test
    void aWaitThatTimesOutIsBusy() {
        AdaptiveConcurrency.Permit held = limiter.tryAcquire(1).orElseThrow();

        assertThat(limiter.acquire(1, Duration.ofMillis(50))).isEmpty();
        held.close();
    }

    @Test
    void raisingTheLimitAdmitsMoreCallsAndClosingTwiceReleasesOnce() {
        AdaptiveConcurrency.Permit first = limiter.tryAcquire(1).orElseThrow();
        AdaptiveConcurrency.Permit second = limiter.acquire(2, Duration.ZERO).orElseThrow();
        assertThat(limiter.active()).isEqualTo(2);

        first.close();
        first.close();
        assertThat(limiter.active()).isEqualTo(1);
        second.close();
    }

    @Test
    void aRecoveredLimitLetsEveryWaitingCallIn() throws Exception {
        AdaptiveConcurrency.Permit first = limiter.tryAcquire(2).orElseThrow();
        AdaptiveConcurrency.Permit second = limiter.tryAcquire(2).orElseThrow();
        CompletableFuture<Optional<AdaptiveConcurrency.Permit>> oneWaiting = waitForPermit(2);
        CompletableFuture<Optional<AdaptiveConcurrency.Permit>> otherWaiting = waitForPermit(2);
        awaitWaiting(2);

        limiter.backOff(2);
        second.close();
        limiter.recover(2);
        first.close();

        assertThat(oneWaiting.get(5, TimeUnit.SECONDS)).isPresent();
        assertThat(otherWaiting.get(5, TimeUnit.SECONDS)).isPresent();
    }

    @Test
    void theQueueIsCapped() throws Exception {
        AdaptiveConcurrency.Permit held = limiter.tryAcquire(1).orElseThrow();
        List<CompletableFuture<Boolean>> queued = new ArrayList<>();
        for (int caller = 0; caller < AdaptiveConcurrency.MAX_WAITING; caller++) {
            queued.add(CompletableFuture.supplyAsync(this::acquireAndRelease, runnable -> Thread.ofVirtual().start(runnable)));
        }
        awaitWaiting(AdaptiveConcurrency.MAX_WAITING);

        long started = System.nanoTime();
        Optional<AdaptiveConcurrency.Permit> refused = limiter.acquire(1, Duration.ofSeconds(30));
        Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

        assertThat(refused).isEmpty();
        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));

        held.close();
        for (CompletableFuture<Boolean> call : queued) {
            assertThat(call.get(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private CompletableFuture<Optional<AdaptiveConcurrency.Permit>> waitForPermit(int configured) {
        return CompletableFuture.supplyAsync(() -> limiter.acquire(configured, Duration.ofSeconds(30)),
            runnable -> Thread.ofVirtual().start(runnable));
    }

    private boolean acquireAndRelease() {
        Optional<AdaptiveConcurrency.Permit> permit = limiter.acquire(1, Duration.ofSeconds(30));
        permit.ifPresent(AdaptiveConcurrency.Permit::close);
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
