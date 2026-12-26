package gg.modl.backend.infrastructure.retry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class UntilStoredTest {
    private final List<Duration> pauses = new ArrayList<>();
    private final AtomicInteger attempts = new AtomicInteger();

    @Test
    void aWriteThatFailsIsTriedAgainUntilItSucceeds() {
        boolean stored = new UntilStored((delay, stop) -> pauses.add(delay)).run(() -> false, () -> failBefore(3));

        assertThat(stored).isTrue();
        assertThat(attempts).hasValue(3);
        assertThat(pauses).containsExactly(UntilStored.RETRY_DELAY, UntilStored.RETRY_DELAY);
    }

    @Test
    void aStopDuringThePauseEndsTheTries() {
        AtomicBoolean stop = new AtomicBoolean();

        boolean stored = new UntilStored((delay, requested) -> stop.set(true)).run(stop::get, () -> failBefore(3));

        assertThat(stored).isFalse();
        assertThat(attempts).hasValue(1);
    }

    @Test
    void nothingIsWrittenOnceTheStopIsRequested() {
        assertThat(new UntilStored((delay, stop) -> pauses.add(delay)).run(() -> true, attempts::incrementAndGet)).isFalse();
        assertThat(attempts).hasValue(0);
    }

    @Test
    void anInterruptEndsTheTriesAndIsKept() {
        boolean stored = new UntilStored((delay, stop) -> {
            throw new InterruptedException();
        }).run(() -> false, () -> failBefore(3));

        assertThat(stored).isFalse();
        assertThat(Thread.interrupted()).isTrue();
    }

    private void failBefore(int successfulAttempt) {
        if (attempts.incrementAndGet() < successfulAttempt) {
            throw new IllegalStateException("the database is away");
        }
    }
}
