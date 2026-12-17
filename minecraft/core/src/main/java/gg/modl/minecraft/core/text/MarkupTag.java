package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class MarkupTag {
    private static final char OPEN = '<';
    private static final char CLOSE = '>';
    private static final char SEPARATOR = ':';
    private static final char CLOSING_MARKER = '/';
    private static final char ESCAPE = '\\';

    final String name;
    final boolean closing;
    final List<String> arguments;
    final int end;

    private MarkupTag(String name, boolean closing, List<String> arguments, int end) {
        this.name = name;
        this.closing = closing;
        this.arguments = Collections.unmodifiableList(arguments);
        this.end = end;
    }

    String argument(int index) {
        return arguments.get(index).toLowerCase(Locale.ROOT);
    }

    String remainder(int from) {
        return String.join(String.valueOf(SEPARATOR), arguments.subList(from, arguments.size()));
    }

    static @Nullable MarkupTag at(String markup, int start) {
        return new Scanner(markup, start + 1).tag();
    }

    private static final class Scanner {
        private final String markup;
        private int index;

        private Scanner(String markup, int index) {
            this.markup = markup;
            this.index = index;
        }

        private @Nullable MarkupTag tag() {
            boolean closing = peek(CLOSING_MARKER);
            if (closing) index++;
            String name = unquoted();
            if (name == null || name.isEmpty()) return null;
            List<String> arguments = new ArrayList<>();
            while (peek(SEPARATOR)) {
                index++;
                String argument = argument();
                if (argument == null) return null;
                arguments.add(argument);
            }
            if (!peek(CLOSE)) return null;
            return new MarkupTag(name.toLowerCase(Locale.ROOT), closing, arguments, index + 1);
        }

        private @Nullable String argument() {
            if (index >= markup.length()) return null;
            char quote = markup.charAt(index);
            return quote == '\'' || quote == '"' ? quoted(quote) : unquoted();
        }

        private @Nullable String quoted(char quote) {
            StringBuilder value = new StringBuilder();
            index++;
            while (index < markup.length()) {
                char character = markup.charAt(index);
                if (character == ESCAPE && index + 1 < markup.length()) {
                    value.append(markup.charAt(index + 1));
                    index += 2;
                } else if (character == quote) {
                    index++;
                    return value.toString();
                } else {
                    value.append(character);
                    index++;
                }
            }
            return null;
        }

        private @Nullable String unquoted() {
            int start = index;
            while (index < markup.length()) {
                char character = markup.charAt(index);
                if (character == SEPARATOR || character == CLOSE) return markup.substring(start, index);
                if (character == OPEN) return null;
                index++;
            }
            return null;
        }

        private boolean peek(char expected) {
            return index < markup.length() && markup.charAt(index) == expected;
        }
    }
}
