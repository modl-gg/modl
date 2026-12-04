package gg.modl.backend.backup;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NightlyBackupScheduleTest {
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final Duration TICK = Duration.ofHours(1);

    @Test
    void anHourSkippedBySpringForwardIsDueOnceAtTheFirstTickAfterIt() {
        List<Instant> due = dueTicks(Instant.parse("2026-03-28T22:00:00Z"), Instant.parse("2026-03-29T06:00:00Z"), 2, BERLIN);

        assertThat(due).containsExactly(Instant.parse("2026-03-29T01:00:00Z"));
    }

    @Test
    void anHourRepeatedByFallBackIsDueOnlyOnce() {
        List<Instant> due = dueTicks(Instant.parse("2026-10-24T20:00:00Z"), Instant.parse("2026-10-25T06:00:00Z"), 2, BERLIN);

        assertThat(due).containsExactly(Instant.parse("2026-10-25T00:00:00Z"));
    }

    @Test
    void theRepeatedHourInNewYorkIsDueOnlyOnce() {
        List<Instant> due = dueTicks(Instant.parse("2026-11-01T02:00:00Z"), Instant.parse("2026-11-01T10:00:00Z"), 1, NEW_YORK);

        assertThat(due).containsExactly(Instant.parse("2026-11-01T05:00:00Z"));
    }

    @Test
    void anOrdinaryDayIsDueOnceAtTheConfiguredHour() {
        List<Instant> due = dueTicks(Instant.parse("2026-06-14T20:00:00Z"), Instant.parse("2026-06-16T20:00:00Z"), 4, BERLIN);

        assertThat(due).containsExactly(Instant.parse("2026-06-15T02:00:00Z"), Instant.parse("2026-06-16T02:00:00Z"));
    }

    @Test
    void aTickDelayedPastTheNextHourStillCountsTheHourItCrossed() {
        Instant previous = local("2026-06-15T03:00", BERLIN);
        Instant late = local("2026-06-15T05:10", BERLIN);

        assertThat(NightlyBackupSchedule.dueBetween(previous, late, 4, BERLIN)).isTrue();
    }

    @Test
    void aWindowThatEndsBeforeTheHourIsNotDue() {
        Instant previous = local("2026-06-15T02:00", BERLIN);
        Instant before = local("2026-06-15T03:59", BERLIN);

        assertThat(NightlyBackupSchedule.dueBetween(previous, before, 4, BERLIN)).isFalse();
    }

    @Test
    void theHourAtTheStartOfTheWindowBelongsToTheWindowBefore() {
        Instant atTheHour = local("2026-06-15T04:00", BERLIN);

        assertThat(NightlyBackupSchedule.dueBetween(atTheHour, atTheHour.plus(TICK), 4, BERLIN)).isFalse();
        assertThat(NightlyBackupSchedule.dueBetween(atTheHour.minus(TICK), atTheHour, 4, BERLIN)).isTrue();
    }

    @Test
    void anEmptyOrBackwardWindowIsNeverDue() {
        Instant atTheHour = local("2026-06-15T04:00", BERLIN);

        assertThat(NightlyBackupSchedule.dueBetween(atTheHour, atTheHour, 4, BERLIN)).isFalse();
        assertThat(NightlyBackupSchedule.dueBetween(atTheHour, atTheHour.minus(TICK), 4, BERLIN)).isFalse();
    }

    private static List<Instant> dueTicks(Instant from, Instant to, int hour, ZoneId zone) {
        List<Instant> due = new ArrayList<>();
        for (Instant tick = from.plus(TICK); !tick.isAfter(to); tick = tick.plus(TICK)) {
            if (NightlyBackupSchedule.dueBetween(tick.minus(TICK), tick, hour, zone)) {
                due.add(tick);
            }
        }
        return due;
    }

    private static Instant local(String dateTime, ZoneId zone) {
        return LocalDateTime.parse(dateTime).atZone(zone).toInstant();
    }
}
