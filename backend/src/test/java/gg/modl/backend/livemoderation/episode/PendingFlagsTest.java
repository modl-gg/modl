package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PendingFlagsTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:30:00Z"));
    private final PendingFlags flags = new PendingFlags(clock);

    @Test
    void aFlagIsCountedForADay() {
        flags.count("4");
        clock.advance(Duration.ofHours(1));
        flags.count("4");
        clock.advance(Duration.ofHours(22));
        assertThat(flags.of("4")).isEqualTo(2);

        clock.advance(Duration.ofHours(1));
        assertThat(flags.snapshot()).isEqualTo(Map.of("4", 1));
        clock.advance(Duration.ofHours(1));
        assertThat(flags.snapshot()).isEmpty();
    }

    @Test
    void aTargetFreesItsPlaceWhenItsLastHourExpires() {
        for (int target = 0; target < PendingFlags.MAX_TARGETS; target++) {
            flags.count("target-" + target);
        }
        clock.advance(Duration.ofHours(1));
        flags.count("late");
        flags.count("target-0");
        assertThat(flags.of("late")).isZero();
        assertThat(flags.of("target-0")).isEqualTo(2);

        clock.advance(Duration.ofHours(PendingFlags.HOURS - 1));
        flags.count("late");

        assertThat(flags.snapshot()).isEqualTo(Map.of("target-0", 1, "late", 1));
    }
}
