package gg.modl.backend.backup;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class NightlyBackupSchedule {
    private NightlyBackupSchedule() {
    }

    public static Instant latestDue(Instant now, int hour, ZoneId zone) {
        LocalDate today = LocalDate.ofInstant(now, zone);
        Instant dueToday = dueOn(today, hour, zone);
        return dueToday.isAfter(now) ? dueOn(today.minusDays(1), hour, zone) : dueToday;
    }

    private static Instant dueOn(LocalDate date, int hour, ZoneId zone) {
        return ZonedDateTime.of(date, LocalTime.of(hour, 0), zone).toInstant();
    }
}
