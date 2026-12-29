package gg.modl.update.state;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

public final class AttemptClock {
    public static final long SERVER_PROCESS_IDLE_SECONDS = 15 * 60;
    public static final long EMBEDDED_IDLE_SECONDS = 180;
    public static final AttemptClock SERVER_PROCESS = new AttemptClock(SERVER_PROCESS_IDLE_SECONDS);
    public static final AttemptClock EMBEDDED = new AttemptClock(EMBEDDED_IDLE_SECONDS);

    private final long floorSeconds;

    private AttemptClock(long floorSeconds) {
        this.floorSeconds = floorSeconds;
    }

    public long windowSeconds(long budgetSeconds) {
        return Math.max(floorSeconds, Heartbeat.boundedBudget(budgetSeconds));
    }

    public boolean stalled(long idleMillis, long budgetSeconds) {
        return idleMillis >= TimeUnit.SECONDS.toMillis(windowSeconds(budgetSeconds));
    }

    public Instant deadline(Instant attemptStartedAt, @Nullable Heartbeat latest) {
        if (latest == null || latest.at().isBefore(attemptStartedAt)) {
            return attemptStartedAt.plusSeconds(floorSeconds);
        }
        return latest.at().plusSeconds(windowSeconds(latest.budgetSeconds()));
    }

    public boolean stalled(Instant attemptStartedAt, @Nullable Heartbeat latest, Instant now) {
        return !now.isBefore(deadline(attemptStartedAt, latest));
    }
}
