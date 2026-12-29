package gg.modl.minecraft.modded.adapter.command;

import org.junit.jupiter.api.Test;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleLinesTest {
    private final ConsoleLines lines = new ConsoleLines();

    @Test
    void theLineTheConsoleReaderTypedRunsAsTypedOnce() {
        String typed = readLine("modl import");
        lines.typed(typed);

        assertTrue(runsTyped(typed));
        assertFalse(runsTyped(typed));
    }

    @Test
    void aTerminalLineIsTypedAsTheTrimmedTextItsHandlerQueues() {
        String handed = Objects.requireNonNull(lines.terminalLine(readLine("  modl status  ")));

        assertEquals("modl status", handed);
        assertTrue(runsTyped(handed.trim()));
    }

    @Test
    void aBlankTerminalLineMarksNothing() {
        lines.terminalLine(readLine("   "));

        assertFalse(runsTyped(""));
        assertNull(lines.terminalLine(null));
    }

    @Test
    void aModQueueingTheSameTextIsNotTheTypedLine() {
        lines.typed(readLine("modl import"));

        assertFalse(runsTyped(readLine("modl import")));
    }

    @Test
    void everythingTheTypedLineRunsIsPartOfIt() {
        String typed = readLine("function example:setup");
        lines.typed(typed);
        AtomicBoolean nested = new AtomicBoolean();

        lines.perform(typed, () -> {
            lines.perform(readLine("modl status"), () -> {
                nested.set(lines.runningTypedLine());
                return null;
            });
            return null;
        });

        assertTrue(nested.get());
        assertFalse(lines.runningTypedLine());
    }

    @Test
    void theResultOfTheLineIsReturned() {
        String typed = readLine("list");
        lines.typed(typed);

        assertEquals(Integer.valueOf(3), lines.perform(typed, () -> 3));
    }

    @Test
    void onlyTheNewestPendingLinesStayTagged() {
        String oldest = readLine("say first");
        lines.typed(oldest);
        for (int line = 0; line < ConsoleLines.PENDING_LIMIT; line++) lines.typed(readLine("say " + line));

        assertFalse(runsTyped(oldest));
    }

    private boolean runsTyped(String line) {
        return lines.perform(line, lines::runningTypedLine);
    }

    private static String readLine(String text) {
        return new String(text.toCharArray());
    }
}
