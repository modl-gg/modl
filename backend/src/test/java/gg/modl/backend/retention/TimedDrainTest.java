package gg.modl.backend.retention;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class TimedDrainTest {
    private static final int BATCH = 500;
    private static final long NANOS_PER_BATCH = Duration.ofMillis(20).toNanos();
    private static final long HOURLY_INFLOW = 120_000;

    @Test
    void aBacklogThatGrowsFasterThanTheOldBatchCapStillShrinksEveryRun() {
        AtomicLong clock = new AtomicLong();
        AtomicLong backlog = new AtomicLong(HOURLY_INFLOW);
        TimedDrain drain = new TimedDrain(BATCH, TimedDrain.SAFETY_MAX_BATCHES_PER_RUN, TimedDrain.DEFAULT_TIME_BUDGET, clock::get);
        List<Long> backlogAfterRuns = new ArrayList<>();

        for (int run = 0; run < 3; run++) {
            backlog.addAndGet(HOURLY_INFLOW);
            long before = backlog.get();
            long removed = drain.drain(size -> {
                clock.addAndGet(NANOS_PER_BATCH);
                long deleted = Math.min(size, backlog.get());
                backlog.addAndGet(-deleted);
                return deleted;
            });
            assertThat(removed).isGreaterThan((long) RetentionBatches.DEFAULT_BATCH_SIZE * RetentionBatches.DEFAULT_MAX_BATCHES_PER_RUN);
            assertThat(backlog.get()).isLessThan(before);
            backlogAfterRuns.add(backlog.get());
        }

        assertThat(backlogAfterRuns).containsOnly(0L);
    }

    @Test
    void aFullBacklogStopsOnceTheTimeBudgetIsSpent() {
        AtomicLong clock = new AtomicLong();
        Duration budget = Duration.ofSeconds(1);
        TimedDrain drain = new TimedDrain(BATCH, TimedDrain.SAFETY_MAX_BATCHES_PER_RUN, budget, clock::get);

        long removed = drain.drain(size -> {
            clock.addAndGet(NANOS_PER_BATCH);
            return size;
        });

        assertThat(removed).isEqualTo(BATCH * (budget.toNanos() / NANOS_PER_BATCH));
    }

    @Test
    void theSafetyCapBoundsARunWhoseClockDoesNotMove() {
        TimedDrain drain = new TimedDrain(BATCH, 7, Duration.ofMinutes(2), () -> 0L);

        assertThat(drain.drain(size -> size)).isEqualTo(7L * BATCH);
    }

    @Test
    void aShortBatchEndsTheRun() {
        List<Integer> sizes = new ArrayList<>();
        TimedDrain drain = new TimedDrain(BATCH, 10, Duration.ofMinutes(2), () -> 0L);

        long removed = drain.drain(size -> {
            sizes.add(size);
            return sizes.size() < 2 ? size : 3;
        });

        assertThat(removed).isEqualTo(BATCH + 3L);
        assertThat(sizes).hasSize(2);
    }
}
