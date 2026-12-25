package gg.modl.backend.infrastructure.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SkippableBucketsTest {
    private static final BucketSpec ONE_PER_HOUR = new BucketSpec("skippable", 1, Duration.ofHours(1));
    private static final String CALLER = "caller";

    private final SkippableBuckets buckets = new SkippableBuckets();

    @Test
    void anEmptyBucketStaysEmptyUntilItsWaitIsSkipped() {
        Bucket bucket = buckets.pool().resolveBucket(ONE_PER_HOUR, CALLER);
        assertThat(bucket.tryConsume(1)).isTrue();
        assertThat(bucket.tryConsume(1)).isFalse();

        buckets.skip(Duration.ofMinutes(30));
        assertThat(bucket.tryConsume(1)).isFalse();

        buckets.skip(Duration.ofMinutes(31));
        assertThat(bucket.tryConsume(1)).isTrue();
        assertThat(bucket.tryConsume(1)).isFalse();
    }

    @Test
    void skippingOnePoolLeavesTheRealClockOfOthersAlone() {
        Bucket real = new BucketPool().resolveBucket(ONE_PER_HOUR, CALLER);
        assertThat(real.tryConsume(1)).isTrue();

        buckets.skip(Duration.ofHours(2));

        assertThat(real.tryConsume(1)).isFalse();
    }
}
