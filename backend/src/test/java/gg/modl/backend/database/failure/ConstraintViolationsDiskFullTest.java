package gg.modl.backend.database.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

class ConstraintViolationsDiskFullTest {
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
    private final ConstraintViolations violations =
        new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(notice, clock));

    @Test
    void aFullDiskIsUnavailableWithItsOwnCodeAndOneNotice() {
        RuntimeException first = violations.translate(diskFull());
        RuntimeException second = violations.translate(diskFull());

        DatabaseUnavailableException unavailable = assertInstanceOf(DatabaseUnavailableException.class, first);
        assertEquals("DATABASE_DISK_FULL", unavailable.code());
        assertInstanceOf(DatabaseUnavailableException.class, second);
        verify(notice, times(1)).publish(DiskFullNotice.MESSAGE);
    }

    @Test
    void aDiskThatStaysFullIsAnnouncedAgainAfterAnHour() {
        violations.translate(diskFull());
        clock.advance(DiskFullNotice.NOTICE_INTERVAL.minusSeconds(1));
        violations.translate(diskFull());

        verify(notice, times(1)).publish(DiskFullNotice.MESSAGE);

        clock.advance(Duration.ofSeconds(1));
        violations.translate(diskFull());
        violations.translate(diskFull());

        verify(notice, times(2)).publish(DiskFullNotice.MESSAGE);
    }

    private static DataAccessException diskFull() {
        return new DataAccessException("write failed", new SQLiteException("database or disk is full", SQLiteErrorCode.SQLITE_FULL));
    }
}
