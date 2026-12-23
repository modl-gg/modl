package gg.modl.backend.retention;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class TimedDrainTest {
    private static final int BATCH = 500;
    private static final long NANOS_PER_BATCH = Duration.ofMillis(20).toNanos();
    private static final long HOURLY_INFLOW = 120_000;
    private static final long FORMER_ROWS_PER_RUN = 100_000;

    @Test
    void aBacklogThatGrowsFasterThanTheFormerBatchCapStillShrinksEveryRun() {
        AtomicLong clock = new AtomicLong();
        AtomicLong backlog = new AtomicLong(HOURLY_INFLOW);
        TimedDrain drain = new TimedDrain(BATCH, TimedDrain.SAFETY_MAX_BATCHES_PER_RUN, TimedDrain.DEFAULT_TIME_BUDGET,
            clock::get, () -> true);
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
            assertThat(removed).isGreaterThan(FORMER_ROWS_PER_RUN);
            assertThat(backlog.get()).isLessThan(before);
            backlogAfterRuns.add(backlog.get());
        }

        assertThat(backlogAfterRuns).containsOnly(0L);
    }

    @Test
    void aFullBacklogStopsOnceTheTimeBudgetIsSpent() {
        AtomicLong clock = new AtomicLong();
        Duration budget = Duration.ofSeconds(1);
        TimedDrain drain = new TimedDrain(BATCH, TimedDrain.SAFETY_MAX_BATCHES_PER_RUN, budget, clock::get, () -> true);

        long removed = drain.drain(size -> {
            clock.addAndGet(NANOS_PER_BATCH);
            return size;
        });

        assertThat(removed).isEqualTo(BATCH * (budget.toNanos() / NANOS_PER_BATCH));
    }

    @Test
    void theSafetyCapBoundsARunWhoseClockDoesNotMove() {
        assertThat(frozen(7).drain(size -> size)).isEqualTo(7L * BATCH);
    }

    @Test
    void aShortBatchEndsTheRun() {
        List<Integer> sizes = new ArrayList<>();

        long removed = frozen(10).drain(size -> {
            sizes.add(size);
            return sizes.size() < 2 ? size : 3;
        });

        assertThat(removed).isEqualTo(BATCH + 3L);
        assertThat(sizes).hasSize(2);
    }

    @Test
    void aPauseStartedDuringTheRunEndsItAfterTheCurrentBatch() {
        AtomicBoolean paused = new AtomicBoolean();
        TimedDrain drain = TimedDrain.pausedBy(paused::get);
        List<Integer> sizes = new ArrayList<>();

        long removed = drain.drain(size -> {
            sizes.add(size);
            paused.set(sizes.size() == 2);
            return size;
        });

        assertThat(removed).isEqualTo(2L * TimedDrain.DEFAULT_BATCH_SIZE);
        assertThat(sizes).hasSize(2);
    }

    @Test
    void aPausedRunDeletesNothing() {
        BulkWorkPause paused = () -> true;

        assertThat(TimedDrain.pausedBy(paused).drain(size -> size)).isZero();
    }

    @Test
    void drainAtMostAsksOnlyForWhatIsLeft() {
        List<Integer> sizes = new ArrayList<>();

        long removed = frozen(10).drainAtMost(1200, size -> {
            sizes.add(size);
            return size;
        });

        assertThat(removed).isEqualTo(1200);
        assertThat(sizes).containsExactly(500, 500, 200);
    }

    @Test
    void drainAtMostStopsWhenNothingMoreIsDeleted() {
        List<Integer> sizes = new ArrayList<>();

        long removed = frozen(10).drainAtMost(1200, size -> {
            sizes.add(size);
            return sizes.size() == 1 ? size : 0;
        });

        assertThat(removed).isEqualTo(500);
        assertThat(sizes).containsExactly(500, 500);
    }

    @Test
    void drainAtMostNeverExceedsTheSafetyCap() {
        assertThat(frozen(3).drainAtMost(1_000_000, size -> size)).isEqualTo(1500);
    }

    @Test
    void aCursorRunFollowsTheCursorUntilItEnds() {
        List<@Nullable Integer> cursors = new ArrayList<>();

        long removed = frozen(10).drainByCursor((@Nullable Integer after, int limit) -> {
            cursors.add(after);
            int position = after == null ? 0 : after;
            return new Step(limit - 7, position < 2 ? Optional.of(position + 1) : Optional.empty());
        });

        assertThat(removed).isEqualTo(3L * (BATCH - 7));
        assertThat(cursors).containsExactly(null, 1, 2);
    }

    @Test
    void aCursorRunStopsOnceTheTimeBudgetIsSpent() {
        AtomicLong clock = new AtomicLong();
        Duration budget = Duration.ofSeconds(1);
        TimedDrain drain = new TimedDrain(BATCH, TimedDrain.SAFETY_MAX_BATCHES_PER_RUN, budget, clock::get, () -> true);

        long removed = drain.drainByCursor((@Nullable Integer after, int limit) -> {
            clock.addAndGet(NANOS_PER_BATCH);
            return new Step(1, Optional.of(after == null ? 1 : after + 1));
        });

        assertThat(removed).isEqualTo(budget.toNanos() / NANOS_PER_BATCH);
    }

    private static TimedDrain frozen(int maxBatches) {
        return new TimedDrain(BATCH, maxBatches, Duration.ofMinutes(2), () -> 0L, () -> true);
    }

    private record Step(long deleted, Optional<Integer> next) implements CursorBatch<Integer> {
    }
}
