package gg.modl.minecraft.replay.format;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReplayTablesTest {
    @Test
    void anIndexResolvesOnlyAgainstEntriesAlreadyRead() throws ReplayFormatException {
        ReplayTables tables = new ReplayTables();

        assertEquals("string index out of range", assertThrows(ReplayFormatException.class, () -> tables.requireString(0)).getMessage());
        assertEquals("block state out of range", assertThrows(ReplayFormatException.class, () -> tables.requireBlockState(0)).getMessage());

        tables.addStrings(2);
        tables.addBlockStates(1);
        tables.addBlockStates(1);

        assertDoesNotThrow(() -> tables.requireString(1));
        assertDoesNotThrow(() -> tables.requireBlockState(1));
        assertThrows(ReplayFormatException.class, () -> tables.requireString(2));
        assertThrows(ReplayFormatException.class, () -> tables.requireBlockState(2));
        assertThrows(ReplayFormatException.class, () -> tables.requireString(-1));
    }

    @Test
    void theTablesStayWithinTheirLimits() throws ReplayFormatException {
        ReplayTables tables = new ReplayTables();
        tables.addStrings(ReplayLimits.MAX_STRINGS);
        tables.addBlockStates(ReplayLimits.MAX_BLOCK_STATES);

        assertEquals("too many strings", assertThrows(ReplayFormatException.class, () -> tables.addStrings(1)).getMessage());
        assertEquals("too many block states", assertThrows(ReplayFormatException.class, () -> tables.addBlockStates(1)).getMessage());
    }
}
