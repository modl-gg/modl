package gg.modl.backend.retention;

import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import java.time.Duration;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

public record TimedDrain(
    int batchSize,
    int maxBatches,
    Duration timeBudget,
    LongSupplier nanoTime,
    BooleanSupplier keepGoing
) {
    public static final int DEFAULT_BATCH_SIZE = 500;
    public static final Duration DEFAULT_TIME_BUDGET = Duration.ofMinutes(2);
    public static final int SAFETY_MAX_BATCHES_PER_RUN = 100_000;

    public static TimedDrain pausedBy(BulkWorkPause pause) {
        return new TimedDrain(DEFAULT_BATCH_SIZE, SAFETY_MAX_BATCHES_PER_RUN, DEFAULT_TIME_BUDGET, System::nanoTime,
            () -> !pause.pausesBulkWork());
    }

    public long drain(IntToLongFunction deleteBatch) {
        return drainAtMost(Long.MAX_VALUE, deleteBatch);
    }

    public long drainAtMost(long total, IntToLongFunction deleteBatch) {
        Run run = new Run();
        long removed = 0;
        while (removed < total && run.allowsAnotherBatch()) {
            int size = (int) Math.min(batchSize, total - removed);
            long deleted = deleteBatch.applyAsLong(size);
            removed += deleted;
            if (deleted < size) {
                break;
            }
        }
        return removed;
    }

    public <K> long drainByCursor(CursorStep<K> step) {
        Run run = new Run();
        long removed = 0;
        @Nullable K after = null;
        while (run.allowsAnotherBatch()) {
            CursorBatch<K> batch = step.delete(after, batchSize);
            removed += batch.deleted();
            Optional<K> next = batch.next();
            if (next.isEmpty()) {
                break;
            }
            after = next.get();
        }
        return removed;
    }

    @FunctionalInterface
    public interface CursorStep<K> {
        CursorBatch<K> delete(@Nullable K after, int limit);
    }

    private final class Run {
        private final long deadline = nanoTime.getAsLong() + timeBudget.toNanos();
        private int batches;

        boolean allowsAnotherBatch() {
            if (batches >= maxBatches || (batches > 0 && nanoTime.getAsLong() - deadline >= 0)) {
                return false;
            }
            batches++;
            return keepGoing.getAsBoolean();
        }
    }
}
