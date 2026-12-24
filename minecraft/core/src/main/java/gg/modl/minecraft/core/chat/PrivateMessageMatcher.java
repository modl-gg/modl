package gg.modl.minecraft.core.chat;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

public final class PrivateMessageMatcher {
    public static final PrivateMessageMatcher NONE = new PrivateMessageMatcher(Collections.<Integer, CommandMatcher>emptyMap());
    private static final char COMMAND_PREFIX = '/';
    private static final String HIDDEN_TEXT = "[REDACTED]";
    private static final int NO_TEXT = -1;

    private final Map<Integer, CommandMatcher> matchersByTextWord;

    private PrivateMessageMatcher(Map<Integer, CommandMatcher> matchersByTextWord) {
        this.matchersByTextWord = matchersByTextWord;
    }

    public static PrivateMessageMatcher of(PrivateMessageCommands commands, Function<String, Collection<String>> platformNames) {
        Map<Integer, CommandMatcher> matchers = new TreeMap<>();
        for (Map.Entry<Integer, List<String>> group : commands.commandsByTextWord().entrySet()) {
            matchers.put(group.getKey(), CommandMatcher.of(group.getValue(), platformNames));
        }
        return new PrivateMessageMatcher(matchers);
    }

    public @Nullable String textOf(String commandLine) {
        int start = textStart(commandLine);
        return start == NO_TEXT ? null : commandLine.substring(start).trim();
    }

    public String withoutText(String commandLine) {
        int start = textStart(commandLine);
        return start == NO_TEXT ? commandLine : commandLine.substring(0, start) + HIDDEN_TEXT;
    }

    private int textStart(String commandLine) {
        for (Map.Entry<Integer, CommandMatcher> group : matchersByTextWord.entrySet()) {
            if (group.getValue().matches(commandLine)) return startOfWord(commandLine, group.getKey());
        }
        return NO_TEXT;
    }

    private static int startOfWord(String commandLine, int wordsBefore) {
        int position = skipBlanks(commandLine, 0);
        while (position < commandLine.length() && commandLine.charAt(position) == COMMAND_PREFIX) position++;
        for (int word = 0; word < wordsBefore; word++) {
            while (position < commandLine.length() && !isBlank(commandLine.charAt(position))) position++;
            position = skipBlanks(commandLine, position);
        }
        return position < commandLine.length() ? position : NO_TEXT;
    }

    private static int skipBlanks(String commandLine, int from) {
        int position = from;
        while (position < commandLine.length() && isBlank(commandLine.charAt(position))) position++;
        return position;
    }

    private static boolean isBlank(char character) {
        return character <= ' ' || Character.isWhitespace(character);
    }
}
