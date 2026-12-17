package gg.modl.minecraft.modded.adapter.command;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.function.Supplier;

public final class ConsoleLines {
    static final int PENDING_LIMIT = 64;

    private static final ConsoleLines VANILLA_CONSOLE = new ConsoleLines();

    private final Deque<String> typed = new ArrayDeque<>();
    private int runningTypedLines;

    ConsoleLines() {
    }

    public static ConsoleLines vanillaConsole() {
        return VANILLA_CONSOLE;
    }

    public synchronized void typed(String line) {
        if (typed.size() == PENDING_LIMIT) typed.removeFirst();
        typed.addLast(line);
    }

    public @Nullable String terminalLine(@Nullable String line) {
        if (line == null) return null;
        String trimmed = line.trim();
        if (!trimmed.isEmpty()) typed(trimmed);
        return trimmed;
    }

    public <T> T perform(String line, Supplier<T> command) {
        if (!take(line)) return command.get();
        runningTypedLines++;
        try {
            return command.get();
        } finally {
            runningTypedLines--;
        }
    }

    boolean runningTypedLine() {
        return runningTypedLines > 0;
    }

    private synchronized boolean take(String line) {
        for (Iterator<String> pending = typed.iterator(); pending.hasNext(); ) {
            if (sameInstance(pending.next(), line)) {
                pending.remove();
                return true;
            }
        }
        return false;
    }

    private static boolean sameInstance(Object pendingLine, Object line) {
        return pendingLine == line;
    }
}
