package gg.modl.minecraft.core.locale;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DurationFormatTest {
    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    private final LocaleManager locale = new LocaleManager();

    @Test
    void anElapsedSpanRendersZeroSecondsThroughTheTemplate() {
        assertEquals("0s", locale.formatSpan(0).legacyText());
        assertEquals("0s", locale.formatSpan(-5 * SECOND).legacyText());
    }

    @Test
    void aPartialSecondRoundsUp() {
        assertEquals("1s", locale.formatSpan(1).legacyText());
        assertEquals("1s", locale.formatSpan(999).legacyText());
    }

    @Test
    void secondsShowOnlyWithoutALargerUnit() {
        assertEquals("59s", locale.formatSpan(59 * SECOND).legacyText());
        assertEquals("1m", locale.formatSpan(MINUTE + 30 * SECOND).legacyText());
    }

    @Test
    void daysHoursAndMinutesAreJoined() {
        assertEquals("1d 2h 3m", locale.formatSpan(DAY + 2 * HOUR + 3 * MINUTE).legacyText());
        assertEquals("1d 3m", locale.formatSpan(DAY + 3 * MINUTE).legacyText());
    }

    @Test
    void theOwnersDurationFormatIsUsed() {
        Map<String, Object> format = mapOf(
                "days", "{days} Tage",
                "hours", "{hours} Std.",
                "minutes", "{minutes} Min.",
                "seconds", "{seconds} Sek.");
        locale.setConfigValues(Collections.<String, Object>singletonMap("duration_format", format));

        assertEquals("1 Tage 2 Std. 3 Min.", locale.formatSpan(DAY + 2 * HOUR + 3 * MINUTE).legacyText());
        assertEquals("0 Sek.", locale.formatSpan(0).legacyText());
    }

    @Test
    void missingOwnerTemplatesFallBackToThePackagedDefaults() {
        locale.setConfigValues(Collections.<String, Object>singletonMap("default_reason", "Rules"));

        assertEquals("2h", locale.formatSpan(2 * HOUR).legacyText());
    }

    @Test
    void aZeroOrNegativeDurationIsPermanent() {
        assertEquals(locale.permanentDurationWord().legacyText(), locale.formatDuration(0).legacyText());
        assertEquals("5m", locale.formatDuration(5 * MINUTE).legacyText());
    }
}
