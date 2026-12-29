package gg.modl.minecraft.core.punishment;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentFlagParserTest {
    private static final long DAY = 24 * 60 * 60 * 1000L;

    private final PunishmentFlagParser parser = PunishmentFlagParser.builder().duration(true).silent(true).build();

    @Test
    void reasonWordsThatStartWithAUnitStayInTheReason() {
        PunishmentFlagParser.Flags flags = parser.parse("using h4x client m8");

        assertEquals(0, flags.getDuration());
        assertEquals("using h4x client m8", flags.getReason());
    }

    @Test
    void aDurationIsTakenOutOfTheReason() {
        PunishmentFlagParser.Flags flags = parser.parse("1d using h4x");

        assertEquals(DAY, flags.getDuration());
        assertEquals("using h4x", flags.getReason());
    }

    @Test
    void aWrittenOutUnitIsADurationAndNotPartOfTheReason() {
        PunishmentFlagParser.Flags flags = parser.parse("1hour spam");

        assertEquals(DAY / 24, flags.getDuration());
        assertEquals("spam", flags.getReason());
    }

    @Test
    void onlyTheFirstDurationIsTaken() {
        PunishmentFlagParser.Flags flags = parser.parse("2d spam 1d -s");

        assertEquals(2 * DAY, flags.getDuration());
        assertEquals("spam 1d", flags.getReason());
        assertTrue(flags.isSilent());
    }

    @Test
    void everyFlagHasALongAndAShortFormInAnyCase() {
        PunishmentFlagParser options = PunishmentFlagParser.builder().silent(true).altBlocking(true).statWipe(true).build();

        for (String flags : Arrays.asList("-ab -sw -s", "-alt-blocking -stat-wipe -silent", "-AB -Stat-Wipe -S")) {
            PunishmentFlagParser.Flags parsed = options.parse("evading " + flags + " again");

            assertTrue(parsed.isAltBlocking(), flags);
            assertTrue(parsed.isStatWipe(), flags);
            assertTrue(parsed.isSilent(), flags);
            assertEquals("evading again", parsed.getReason(), flags);
        }
    }

    @Test
    void theSilentChoiceIsOnlyMadeByAFlagAndSilentWins() {
        PunishmentFlagParser options = PunishmentFlagParser.builder().silent(true).publicly(true).build();

        assertEquals(Optional.empty(), options.parse("in public chat").getSilentChoice());
        assertEquals("in public chat", options.parse("in public chat").getReason());
        for (String flags : Arrays.asList("-public", "-Public", "-public -public")) {
            assertEquals(Optional.of(false), options.parse("spam " + flags + " again").getSilentChoice(), flags);
            assertEquals("spam again", options.parse("spam " + flags + " again").getReason(), flags);
        }
        for (String flags : Arrays.asList("-s", "-silent", "-s -s", "-s -public", "-public -silent")) {
            assertEquals(Optional.of(true), options.parse("spam " + flags + " again").getSilentChoice(), flags);
            assertEquals("spam again", options.parse("spam " + flags + " again").getReason(), flags);
        }
    }

    @Test
    void severityNamesAndTheirAliasesMeanTheSameLevel() {
        assertEquals("low", severityOf("-lenient"));
        assertEquals("low", severityOf("-severity Lenient"));
        assertEquals("regular", severityOf("-regular"));
        assertEquals("regular", severityOf("-normal"));
        assertEquals("regular", severityOf("-severity normal"));
        assertEquals("severe", severityOf("-severe"));
        assertEquals("severe", severityOf("-severity aggravated"));
        assertEquals("extreme", severityOf("-severity extreme"));
        assertNull(severityOf("spam"));
    }

    @Test
    void aFlagTheCommandDoesNotSupportStaysInTheReason() {
        PunishmentFlagParser.Flags flags = PunishmentFlagParser.builder().build().parse("1d -ab -sw -s -public -severe spam");

        assertEquals("1d -ab -sw -s -public -severe spam", flags.getReason());
        assertEquals(0, flags.getDuration());
        assertFalse(flags.isAltBlocking());
        assertFalse(flags.isStatWipe());
        assertFalse(flags.isSilent());
        assertEquals(Optional.empty(), flags.getSilentChoice());
        assertNull(flags.getSeverity());
    }

    private static @Nullable String severityOf(String args) {
        return PunishmentFlagParser.builder().severity(true).build().parse(args).getSeverity();
    }
}
