package gg.modl.backend.ai.capability;

import java.time.Duration;
import java.time.Instant;

public enum UsageWindow {
    HOUR(Duration.ofHours(1)),
    DAY(Duration.ofDays(1));

    private final Duration length;

    UsageWindow(Duration length) {
        this.length = length;
    }

    public long bucketOf(Instant instant) {
        return Math.floorDiv(instant.getEpochSecond(), length.toSeconds());
    }

    public Instant endOf(long bucket) {
        return Instant.ofEpochSecond((bucket + 1) * length.toSeconds());
    }
}
