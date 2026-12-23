package gg.modl.backend.livemoderation.budget;

import gg.modl.backend.ai.capability.UsageWindow;
import java.time.Duration;
import java.time.Instant;

public final class UsageWindowEnds {
    private UsageWindowEnds() {
    }

    public static Instant endOf(UsageWindow window, Instant now) {
        long seconds = switch (window) {
            case HOUR -> Duration.ofHours(1).toSeconds();
            case DAY -> Duration.ofDays(1).toSeconds();
        };
        return Instant.ofEpochSecond((window.bucketOf(now) + 1) * seconds);
    }

    public static Instant startOfDay(Instant now) {
        return Instant.ofEpochSecond(UsageWindow.DAY.bucketOf(now) * Duration.ofDays(1).toSeconds());
    }
}
