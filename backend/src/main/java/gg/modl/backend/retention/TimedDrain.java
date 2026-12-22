package gg.modl.backend.retention;

import java.time.Duration;
import java.util.function.IntToLongFunction;
import java.util.function.LongSupplier;

public record TimedDrain(int batchSize, int maxBatches, Duration timeBudget, LongSupplier nanoTime) {
    public static final Duration DEFAULT_TIME_BUDGET = Duration.ofMinutes(2);
    public static final int SAFETY_MAX_BATCHES_PER_RUN = 100_000;
    public static final TimedDrain DEFAULT = new TimedDrain(RetentionBatches.DEFAULT_BATCH_SIZE, SAFETY_MAX_BATCHES_PER_RUN,
        DEFAULT_TIME_BUDGET, System::nanoTime);

    public long drain(IntToLongFunction deleteBatch) {
        long deadline = nanoTime.getAsLong() + timeBudget.toNanos();
        long removed = 0;
        for (int batch = 0; batch < maxBatches; batch++) {
            long deleted = deleteBatch.applyAsLong(batchSize);
            removed += deleted;
            if (deleted < batchSize || nanoTime.getAsLong() - deadline >= 0) {
                break;
            }
        }
        return removed;
    }
}
