package gg.modl.backend.punishment.service;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

public record PunishmentDurationCap(@Nullable Duration longest) {
    public static final PunishmentDurationCap NONE = new PunishmentDurationCap(null);

    public static PunishmentDurationCap atMost(Duration longest) {
        if (longest.isNegative() || longest.isZero()) {
            throw new IllegalArgumentException("A duration cap must be positive");
        }
        return new PunishmentDurationCap(longest);
    }

    @Nullable Long apply(@Nullable Long duration) {
        if (longest == null) {
            return duration;
        }
        long cap = longest.toMillis();
        return duration == null || duration <= 0 ? cap : Math.min(duration, cap);
    }
}
