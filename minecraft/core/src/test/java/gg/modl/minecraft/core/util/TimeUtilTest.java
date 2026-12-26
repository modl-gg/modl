package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeUtilTest {
    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;
    private static final long WEEK = 7 * DAY;
    private static final long MONTH = 30 * DAY;
    private static final long YEAR = 365 * DAY;

    @Test
    void readsANumberWithAUnit() {
        assertEquals(DAY, TimeUtil.getDuration("1d"));
        assertEquals(2 * MONTH, TimeUtil.getDuration("2mo"));
        assertEquals(30 * MINUTE, TimeUtil.getDuration("30m"));
        assertEquals(10 * SECOND, TimeUtil.getDuration("10s"));
        assertEquals(WEEK, TimeUtil.getDuration("1w"));
        assertEquals(3 * HOUR, TimeUtil.getDuration("3hours"));
        assertEquals(5 * MINUTE, TimeUtil.getDuration("5Minutes"));
    }

    @Test
    void readsEveryCommonSpellingOfAUnit() {
        for (String second : new String[] {"1s", "1sec", "1secs", "1second", "1seconds"}) {
            assertEquals(SECOND, TimeUtil.getDuration(second), second);
        }
        for (String minute : new String[] {"1m", "1min", "1mins", "1minute", "1minutes"}) {
            assertEquals(MINUTE, TimeUtil.getDuration(minute), minute);
        }
        for (String hour : new String[] {"1h", "1hr", "1hrs", "1hour", "1hours"}) {
            assertEquals(HOUR, TimeUtil.getDuration(hour), hour);
        }
        for (String month : new String[] {"1mo", "1mos", "1month", "1months"}) {
            assertEquals(MONTH, TimeUtil.getDuration(month), month);
        }
        for (String year : new String[] {"1y", "1yr", "1yrs", "1year", "1years"}) {
            assertEquals(YEAR, TimeUtil.getDuration(year), year);
        }
    }

    @Test
    void combinesSeveralTerms() {
        assertEquals(HOUR + 30 * MINUTE, TimeUtil.getDuration("1hour30min"));
        assertEquals(367 * DAY, TimeUtil.getDuration("1y2d"));
        assertEquals(DAY + 12 * HOUR, TimeUtil.getDuration("1d12h"));
        assertEquals(DAY + 2 * HOUR, TimeUtil.getDuration("1d2h"));
        assertEquals(MONTH + WEEK + 30 * SECOND, TimeUtil.getDuration("1mo1w30sec"));
    }

    @Test
    void wordsThatStartWithAUnitAreNotDurations() {
        for (String word : new String[] {"h4x", "m8", "m8s", "w8", "d2", "d5", "s1mple", "3rd", "5v5"}) {
            assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration(word), word);
        }
    }

    @Test
    void unknownUnitsAndBareParts() {
        for (String word : new String[] {"1x2d", "1d5x", "5ms", "d", "5", "", "1d 2h", "-1d"}) {
            assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration(word), word);
        }
    }

    @Test
    void zeroCountsAreNotDurations() {
        assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration("0d"));
        assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration("1d0h"));
    }

    @Test
    void durationsThatOverflowAreRejected() {
        assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration("2000000000mo2000000000mo"));
        assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration("999999999999d"));
        assertEquals(TimeUtil.NO_DURATION, TimeUtil.getDuration("99999999999999999999s"));
    }
}
