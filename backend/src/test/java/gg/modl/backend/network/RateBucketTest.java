package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RateBucketTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));

    @Test
    void aNewBucketAllowsItsLimitAndThenRefusesUntilItRefills() {
        RateBucket bucket = new RateBucket(4, clock);

        for (int attempt = 0; attempt < 4; attempt++) {
            assertThat(bucket.tryAcquire()).isTrue();
        }
        assertThat(bucket.tryAcquire()).isFalse();

        clock.advance(Duration.ofMillis(250));
        assertThat(bucket.tryAcquire()).isTrue();
        assertThat(bucket.tryAcquire()).isFalse();
    }

    @Test
    void anIdleBucketNeverHoldsMoreThanItsLimit() {
        RateBucket bucket = new RateBucket(2, clock);

        clock.advance(Duration.ofMinutes(5));

        assertThat(bucket.tryAcquire()).isTrue();
        assertThat(bucket.tryAcquire()).isTrue();
        assertThat(bucket.tryAcquire()).isFalse();
    }

    @Test
    void aBurstLetsAFullRoundThroughAtOnceAndRefillsAtTheSteadyRate() {
        RateBucket bucket = new RateBucket(2, 5, clock);

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(bucket.tryAcquire()).isTrue();
        }
        assertThat(bucket.tryAcquire()).isFalse();

        clock.advance(Duration.ofMillis(500));
        assertThat(bucket.tryAcquire()).isTrue();
        assertThat(bucket.tryAcquire()).isFalse();
    }
}
