package gg.modl.backend.livemoderation;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LiveStatsTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
    private final LiveStats stats = new LiveStats(clock);

    @Test
    void countsAreKeptPerHourAndCounter() {
        stats.add(LiveStats.Counter.LINES, 10);
        stats.add(LiveStats.Counter.FLAGS, 2);
        stats.add(LiveStats.Counter.LINES, 0);

        assertThat(stats.lastHour(LiveStats.Counter.LINES)).isEqualTo(10);
        assertThat(stats.lastHour(LiveStats.Counter.FLAGS)).isEqualTo(2);
        assertThat(stats.lastHour(LiveStats.Counter.ESCALATIONS)).isZero();
    }

    @Test
    void theMeasuredRatePerDayCoversOnlyTheHoursWithData() {
        stats.add(LiveStats.Counter.ESCALATIONS, 12);
        clock.advance(Duration.ofHours(1));
        stats.add(LiveStats.Counter.ESCALATIONS, 12);

        LiveStats.Window window = stats.measured(LiveStats.Counter.ESCALATIONS);

        assertThat(window.total()).isEqualTo(24);
        assertThat(window.hours()).isEqualTo(2);
        assertThat(window.perDay()).isEqualTo(288);
    }

    @Test
    void nothingMeasuredCoversNoHours() {
        LiveStats.Window window = stats.measured(LiveStats.Counter.ESCALATIONS);

        assertThat(window.hours()).isZero();
        assertThat(window.perDay()).isZero();
    }

    @Test
    void aBucketIsReusedOnlyForItsOwnHour() {
        stats.add(LiveStats.Counter.LINES, 5);
        clock.advance(Duration.ofHours(LiveStats.HOURS));

        assertThat(stats.lastHour(LiveStats.Counter.LINES)).isZero();
        stats.add(LiveStats.Counter.LINES, 1);
        assertThat(stats.lastHour(LiveStats.Counter.LINES)).isEqualTo(1);
        assertThat(stats.measured(LiveStats.Counter.LINES).total()).isEqualTo(1);
    }

    @Test
    void theLastHourCarriesTheUnexpiredShareOfThePreviousHour() {
        clock.advance(Duration.ofMinutes(59));
        stats.add(LiveStats.Counter.LINES, 60);
        clock.advance(Duration.ofMinutes(16));
        stats.add(LiveStats.Counter.LINES, 10);

        assertThat(stats.lastHour(LiveStats.Counter.LINES)).isEqualTo(55);
    }
}
