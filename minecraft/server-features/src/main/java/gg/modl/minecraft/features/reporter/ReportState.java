package gg.modl.minecraft.features.reporter;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import org.jspecify.annotations.Nullable;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class ReportState {
    static final long FIRST_RETRY_DELAY_MS = 5_000L;
    static final ReportState IDLE = new ReportState(false, null, 0, 0L);
    private static final int MAX_DOUBLINGS = 20;

    private final boolean inFlight;
    private final @Nullable Long reportedAt;
    private final int failures;
    private final long failedAt;

    boolean isInFlight() {
        return inFlight;
    }

    boolean admits(long now, long cooldownMs) {
        return !inFlight && remainingWait(now, cooldownMs) <= 0;
    }

    long remainingWait(long now, long cooldownMs) {
        return Math.max(remainingCooldown(now, cooldownMs), remainingRetryDelay(now, cooldownMs));
    }

    boolean isOver(long now, long cooldownMs) {
        return admits(now, cooldownMs)
                && (failures == 0 || now - failedAt >= 2 * longestRetryDelay(cooldownMs));
    }

    ReportState started() {
        return new ReportState(true, reportedAt, failures, failedAt);
    }

    ReportState succeeded(long now) {
        return new ReportState(false, now, 0, 0L);
    }

    ReportState failed(long now) {
        return new ReportState(false, reportedAt, failures + 1, now);
    }

    private long remainingCooldown(long now, long cooldownMs) {
        Long reported = reportedAt;
        return reported == null ? 0 : cooldownMs - (now - reported);
    }

    private long remainingRetryDelay(long now, long cooldownMs) {
        if (failures == 0) return 0;
        long delay = FIRST_RETRY_DELAY_MS << Math.min(failures - 1, MAX_DOUBLINGS);
        return Math.min(delay, longestRetryDelay(cooldownMs)) - (now - failedAt);
    }

    private static long longestRetryDelay(long cooldownMs) {
        return Math.max(FIRST_RETRY_DELAY_MS, cooldownMs);
    }
}
