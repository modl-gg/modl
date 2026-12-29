package gg.modl.backend.analytics.repository;

import java.time.Duration;
import java.time.Instant;
import org.jooq.Field;

public final class TimeBuckets {
    public static final long DAY_MILLIS = Duration.ofDays(1).toMillis();

    private TimeBuckets() {
    }

    public static Field<Long> dayStart(Field<Instant> column) {
        Field<Long> millis = column.coerce(Long.class);
        return millis.minus(millis.mod(DAY_MILLIS).plus(DAY_MILLIS).mod(DAY_MILLIS));
    }
}
