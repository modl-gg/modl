package gg.modl.backend.infrastructure.ratelimit;

import io.github.bucket4j.TimeMeter;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

public final class SkippableBuckets {
    private final AtomicLong skippedNanos = new AtomicLong();
    private final BucketPool pool = new BucketPool(new SkippingTimeMeter());

    public BucketPool pool() {
        return pool;
    }

    public void skip(Duration duration) {
        skippedNanos.addAndGet(duration.toNanos());
    }

    private final class SkippingTimeMeter implements TimeMeter {
        @Override
        public long currentTimeNanos() {
            return SYSTEM_MILLISECONDS.currentTimeNanos() + skippedNanos.get();
        }

        @Override
        public boolean isWallClockBased() {
            return SYSTEM_MILLISECONDS.isWallClockBased();
        }
    }
}
