package gg.modl.minecraft.core.punishment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void onlyTheFirstDurationIsTaken() {
        PunishmentFlagParser.Flags flags = parser.parse("2d spam 1d -s");

        assertEquals(2 * DAY, flags.getDuration());
        assertEquals("spam 1d", flags.getReason());
        assertTrue(flags.isSilent());
    }
}
