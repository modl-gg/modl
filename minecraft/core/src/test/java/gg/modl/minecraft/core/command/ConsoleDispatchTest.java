package gg.modl.minecraft.core.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleDispatchTest {
    @Test
    void onlyConsoleInputIsTheLocalConsole() {
        assertEquals(CommandOrigin.serverConsole(), ConsoleDispatch.CONSOLE_INPUT.origin());
        for (ConsoleDispatch dispatch : ConsoleDispatch.values()) {
            assertEquals(dispatch == ConsoleDispatch.CONSOLE_INPUT, dispatch.origin().isLocalConsole(), dispatch.name());
        }
    }

    @Test
    void aFunctionAndAnotherPluginsDispatchActAsTheConsole() {
        assertEquals(CommandOrigin.function(), ConsoleDispatch.FUNCTION.origin());
        assertEquals(CommandOrigin.indirectConsole(), ConsoleDispatch.OTHER.origin());
        for (ConsoleDispatch dispatch : ConsoleDispatch.values()) {
            assertTrue(dispatch.origin().actsAsConsole(), dispatch.name());
        }
        assertFalse(ConsoleDispatch.FUNCTION.origin().isThisServersConsole());
        assertTrue(ConsoleDispatch.OTHER.origin().isThisServersConsole());
    }
}
