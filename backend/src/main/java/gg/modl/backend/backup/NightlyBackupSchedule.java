package gg.modl.backend.backup;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class NightlyBackupSchedule {
    private NightlyBackupSchedule() {
    }

    public static boolean dueBetween(Instant after, Instant through, int hour, ZoneId zone) {
        if (!through.isAfter(after)) {
            return false;
        }
        LocalTime time = LocalTime.of(hour, 0);
        LocalDate last = LocalDate.ofInstant(through, zone);
        for (LocalDate date = LocalDate.ofInstant(after, zone); !date.isAfter(last); date = date.plusDays(1)) {
            Instant scheduled = ZonedDateTime.of(date, time, zone).toInstant();
            if (scheduled.isAfter(after) && !scheduled.isAfter(through)) {
                return true;
            }
        }
        return false;
    }
}
