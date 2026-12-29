package gg.modl.update.json;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Json {
    static final int MAX_DEPTH = 32;
    static final int MAX_NUMBER_LENGTH = 256;

    private final String text;
    private int position;

    private Json(String text) {
        this.text = text;
    }

    public static Map<String, Object> readObject(byte[] content) throws IOException {
        Json reader = new Json(decode(content));
        reader.skipWhitespace();
        @Nullable Object value = reader.value(0);
        reader.skipWhitespace();
        if (reader.position != reader.text.length()) {
            throw reader.problem("has content after the JSON value");
        }
        if (!(value instanceof Map)) {
            throw new IOException("The JSON value is not an object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> object = (Map<String, Object>) value;
        return object;
    }

    public static byte[] write(Map<String, ?> object) {
        StringBuilder out = new StringBuilder();
        writeValue(out, object, 0);
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String decode(byte[] content) throws IOException {
        int start = content.length >= 3 && (content[0] & 0xFF) == 0xEF && (content[1] & 0xFF) == 0xBB && (content[2] & 0xFF) == 0xBF ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content, start, content.length - start)).toString();
        } catch (CharacterCodingException e) {
            throw new IOException("The JSON is not valid UTF-8", e);
        }
    }

    private @Nullable Object value(int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw problem("is nested deeper than " + MAX_DEPTH + " levels");
        }
        if (position >= text.length()) {
            throw problem("ends unexpectedly");
        }
        char next = text.charAt(position);
        switch (next) {
            case '{':
                return object(depth);
            case '[':
                return array(depth);
            case '"':
                return string();
            case 't':
                literal("true");
                return true;
            case 'f':
                literal("false");
                return false;
            case 'n':
                literal("null");
                return null;
            default:
                return number();
        }
    }

    private Map<String, Object> object(int depth) throws IOException {
        position++;
        Map<String, Object> object = new LinkedHashMap<String, Object>();
        skipWhitespace();
        if (peek('}')) {
            position++;
            return object;
        }
        while (true) {
            skipWhitespace();
            if (!peek('"')) {
                throw problem("has an object key that is not a string");
            }
            String key = string();
            if (object.containsKey(key)) {
                throw problem("repeats the key " + key);
            }
            skipWhitespace();
            expect(':');
            skipWhitespace();
            object.put(key, value(depth + 1));
            skipWhitespace();
            if (peek(',')) {
                position++;
                continue;
            }
            expect('}');
            return object;
        }
    }

    private List<Object> array(int depth) throws IOException {
        position++;
        List<Object> array = new ArrayList<Object>();
        skipWhitespace();
        if (peek(']')) {
            position++;
            return array;
        }
        while (true) {
            skipWhitespace();
            array.add(value(depth + 1));
            skipWhitespace();
            if (peek(',')) {
                position++;
                continue;
            }
            expect(']');
            return array;
        }
    }

    private String string() throws IOException {
        position++;
        StringBuilder out = new StringBuilder();
        while (true) {
            if (position >= text.length()) {
                throw problem("has an unterminated string");
            }
            char next = text.charAt(position++);
            if (next == '"') {
                return out.toString();
            }
            if (next < 0x20) {
                throw problem("has a control character in a string");
            }
            if (next != '\\') {
                out.append(next);
                continue;
            }
            if (position >= text.length()) {
                throw problem("has an unterminated escape");
            }
            char escape = text.charAt(position++);
            switch (escape) {
                case '"':
                case '\\':
                case '/':
                    out.append(escape);
                    break;
                case 'b':
                    out.append('\b');
                    break;
                case 'f':
                    out.append('\f');
                    break;
                case 'n':
                    out.append('\n');
                    break;
                case 'r':
                    out.append('\r');
                    break;
                case 't':
                    out.append('\t');
                    break;
                case 'u':
                    out.append(unicodeEscape());
                    break;
                default:
                    throw problem("has an invalid escape");
            }
        }
    }

    private char unicodeEscape() throws IOException {
        if (position + 4 > text.length()) {
            throw problem("has a short unicode escape");
        }
        int value = 0;
        for (int i = 0; i < 4; i++) {
            int digit = Character.digit(text.charAt(position++), 16);
            if (digit < 0) {
                throw problem("has an invalid unicode escape");
            }
            value = value * 16 + digit;
        }
        return (char) value;
    }

    private Number number() throws IOException {
        int start = position;
        if (peek('-')) {
            position++;
        }
        int integerStart = position;
        digits();
        if (position == integerStart || (text.charAt(integerStart) == '0' && position - integerStart > 1)) {
            throw problem("has an invalid number");
        }
        boolean integral = true;
        if (peek('.')) {
            integral = false;
            position++;
            requireDigits();
        }
        if (peek('e') || peek('E')) {
            integral = false;
            position++;
            if (peek('+') || peek('-')) {
                position++;
            }
            requireDigits();
        }
        String number = text.substring(start, position);
        if (number.length() > MAX_NUMBER_LENGTH) {
            throw problem("has a number longer than " + MAX_NUMBER_LENGTH + " characters");
        }
        if (integral) {
            try {
                return Long.valueOf(number);
            } catch (NumberFormatException e) {
                return exact(number);
            }
        }
        return exact(number);
    }

    private JsonNumber exact(String number) throws IOException {
        try {
            return new JsonNumber(number);
        } catch (NumberFormatException e) {
            throw problem("has a number out of range");
        }
    }

    private void digits() {
        while (position < text.length() && text.charAt(position) >= '0' && text.charAt(position) <= '9') {
            position++;
        }
    }

    private void requireDigits() throws IOException {
        int start = position;
        digits();
        if (position == start) {
            throw problem("has an invalid number");
        }
    }

    private void literal(String expected) throws IOException {
        if (!text.startsWith(expected, position)) {
            throw problem("has an invalid value");
        }
        position += expected.length();
    }

    private void expect(char expected) throws IOException {
        if (!peek(expected)) {
            throw problem("expects '" + expected + "'");
        }
        position++;
    }

    private boolean peek(char expected) {
        return position < text.length() && text.charAt(position) == expected;
    }

    private void skipWhitespace() {
        while (position < text.length()) {
            char next = text.charAt(position);
            if (next != ' ' && next != '\t' && next != '\n' && next != '\r') {
                return;
            }
            position++;
        }
    }

    private IOException problem(String what) {
        return new IOException("The JSON " + what + " at offset " + position);
    }

    private static void writeValue(StringBuilder out, @Nullable Object value, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("The JSON value is nested deeper than " + MAX_DEPTH + " levels");
        }
        if (value == null) {
            out.append("null");
        } else if (value instanceof String) {
            writeString(out, (String) value);
        } else if (value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte) {
            out.append(((Number) value).longValue());
        } else if (value instanceof JsonNumber) {
            out.append(((JsonNumber) value).text());
        } else if (value instanceof Map) {
            writeObject(out, (Map<?, ?>) value, depth);
        } else if (value instanceof List) {
            writeArray(out, (List<?>) value, depth);
        } else {
            throw new IllegalArgumentException("The JSON writer does not write " + value.getClass().getName());
        }
    }

    private static void writeObject(StringBuilder out, Map<?, ?> object, int depth) {
        out.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            if (!(entry.getKey() instanceof String)) {
                throw new IllegalArgumentException("A JSON object key must be a string");
            }
            if (!first) {
                out.append(',');
            }
            first = false;
            writeString(out, (String) entry.getKey());
            out.append(':');
            writeValue(out, entry.getValue(), depth + 1);
        }
        out.append('}');
    }

    private static void writeArray(StringBuilder out, List<?> array, int depth) {
        out.append('[');
        for (int i = 0; i < array.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            writeValue(out, array.get(i), depth + 1);
        }
        out.append(']');
    }

    private static void writeString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char next = value.charAt(i);
            switch (next) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (next < 0x20 || next == '\u2028' || next == '\u2029') {
                        out.append(String.format("\\u%04x", (int) next));
                    } else {
                        out.append(next);
                    }
            }
        }
        out.append('"');
    }
}
