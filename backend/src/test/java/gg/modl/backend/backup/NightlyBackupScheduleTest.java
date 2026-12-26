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
    void theLatestDueTimeIsTodaysFromTheHourOnAndYesterdaysBeforeIt() {
        assertThat(NightlyBackupSchedule.latestDue(local("2026-06-15T03:59", BERLIN), 4, BERLIN)).isEqualTo(local("2026-06-14T04:00", BERLIN));
        assertThat(NightlyBackupSchedule.latestDue(local("2026-06-15T04:00", BERLIN), 4, BERLIN)).isEqualTo(local("2026-06-15T04:00", BERLIN));
        assertThat(NightlyBackupSchedule.latestDue(local("2026-06-15T23:10", BERLIN), 4, BERLIN)).isEqualTo(local("2026-06-15T04:00", BERLIN));
    }

    private static List<Instant> dueTicks(Instant from, Instant to, int hour, ZoneId zone) {
        List<Instant> due = new ArrayList<>();
        Instant lastBackup = from;
        for (Instant tick = from.plus(TICK); !tick.isAfter(to); tick = tick.plus(TICK)) {
            if (NightlyBackupSchedule.latestDue(tick, hour, zone).isAfter(lastBackup)) {
                due.add(tick);
                lastBackup = tick;
            }
        }
        return due;
    }

    private static Instant local(String dateTime, ZoneId zone) {
        return LocalDateTime.parse(dateTime).atZone(zone).toInstant();
    }
}
