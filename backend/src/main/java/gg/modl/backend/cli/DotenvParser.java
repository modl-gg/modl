package gg.modl.backend.cli;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DotenvParser {
    private static final Pattern ASSIGNMENT = Pattern.compile("\\s*(?:export\\s+)?([A-Za-z_][A-Za-z0-9_.-]*)\\s*=(.*)");
    private static final Pattern UNQUOTED_COMMENT = Pattern.compile("(?:^|\\s)#.*");
    private static final Pattern AFTER_QUOTE = Pattern.compile("\\s*|\\s+#.*");
    private static final String BYTE_ORDER_MARK = "\uFEFF";
    private static final char COMMENT = '#';
    private static final char SINGLE_QUOTE = '\'';
    private static final char DOUBLE_QUOTE = '"';
    private static final char ESCAPE = '\\';

    private DotenvParser() {
    }

    static Map<String, String> parse(String text) {
        Map<String, String> entries = new LinkedHashMap<>();
        List<String> lines = (text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text).lines().toList();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (isIgnored(line)) {
                continue;
            }
            int number = index + 1;
            Matcher assignment = ASSIGNMENT.matcher(line);
            if (!assignment.matches()) {
                throw InvalidDotenvException.malformedLine(number);
            }
            String name = assignment.group(1);
            entries.put(name, value(assignment.group(2), number, name));
        }
        return entries;
    }

    private static boolean isIgnored(String line) {
        String content = line.strip();
        return content.isEmpty() || content.charAt(0) == COMMENT;
    }

    private static String value(String written, int line, String name) {
        String value = written.strip();
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first != SINGLE_QUOTE && first != DOUBLE_QUOTE) {
            return UNQUOTED_COMMENT.matcher(written).replaceFirst("").strip();
        }
        int end = closingQuote(value, first);
        if (end < 0 || !AFTER_QUOTE.matcher(value.substring(end + 1)).matches()) {
            throw InvalidDotenvException.malformedValue(line, name);
        }
        String quoted = value.substring(1, end);
        return first == DOUBLE_QUOTE ? unescaped(quoted) : quoted;
    }

    private static int closingQuote(String value, char quote) {
        for (int index = 1; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current == quote) {
                return index;
            }
            if (current == ESCAPE && quote == DOUBLE_QUOTE) {
                index++;
            }
        }
        return -1;
    }

    private static String unescaped(String quoted) {
        StringBuilder value = new StringBuilder(quoted.length());
        for (int index = 0; index < quoted.length(); index++) {
            char current = quoted.charAt(index);
            if (current != ESCAPE || index + 1 == quoted.length()) {
                value.append(current);
                continue;
            }
            index++;
            char escaped = quoted.charAt(index);
            switch (escaped) {
                case 'n' -> value.append('\n');
                case 'r' -> value.append('\r');
                case 't' -> value.append('\t');
                case ESCAPE, DOUBLE_QUOTE, '$' -> value.append(escaped);
                default -> value.append(ESCAPE).append(escaped);
            }
        }
        return value.toString();
    }
}
