package gg.modl.update;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public final class AttemptClock {
    public static final long START_BUDGET_SECONDS = 15 * 60;

    private AttemptClock() {
    }

    public static Instant deadline(Instant attemptStartedAt, @Nullable Heartbeat latest) {
        Instant startDeadline = attemptStartedAt.plusSeconds(START_BUDGET_SECONDS);
        if (latest == null || latest.at().isBefore(attemptStartedAt)) {
            return startDeadline;
        }
        Instant heartbeatDeadline = latest.deadline();
        return heartbeatDeadline.isAfter(startDeadline) ? heartbeatDeadline : startDeadline;
    }

    public static boolean stalled(Instant attemptStartedAt, @Nullable Heartbeat latest, Instant now) {
        return now.isAfter(deadline(attemptStartedAt, latest));
    }
}
