package gg.modl.backend.infrastructure.util;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public final class EditStamp {
    private static final Duration SMALLEST_STEP = Duration.ofMillis(1);

    private EditStamp() {
    }

    public static Instant after(Instant stored, Instant now) {
        Instant earliest = stored.plus(SMALLEST_STEP);
        return now.isBefore(earliest) ? earliest : now;
    }

    public static boolean matches(Instant stored, @Nullable Long expectedMillis) {
        return expectedMillis == null || expectedMillis == stored.toEpochMilli();
    }
}
