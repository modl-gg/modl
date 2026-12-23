package gg.modl.chat.vectors;

public final class CodePointEscapes {
    private static final String ESCAPE_START = "\\u{";
    private static final char ESCAPE_END = '}';
    private static final int HEX = 16;
    private static final int FIRST_PRINTABLE = ' ';
    private static final int DELETE = 0x7F;
    private static final char[] HEX_DIGITS = "0123456789ABCDEF".toCharArray();
    private static final int NIBBLE = 4;
    private static final int NIBBLE_MASK = 0xF;

    private CodePointEscapes() {
    }

    public static String unescape(String field) {
        StringBuilder text = new StringBuilder(field.length());
        int index = 0;
        while (index < field.length()) {
            if (field.startsWith(ESCAPE_START, index)) {
                int end = field.indexOf(ESCAPE_END, index);
                if (end < 0) {
                    throw new IllegalArgumentException("An escape in \"" + field + "\" is not closed");
                }
                text.appendCodePoint(Integer.parseInt(field.substring(index + ESCAPE_START.length(), end), HEX));
                index = end + 1;
            } else {
                text.append(field.charAt(index));
                index++;
            }
        }
        return text.toString();
    }

    public static String escape(String text) {
        StringBuilder escaped = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            index += Character.charCount(codePoint);
            if (codePoint >= FIRST_PRINTABLE && codePoint < DELETE) {
                escaped.appendCodePoint(codePoint);
            } else {
                escaped.append(ESCAPE_START).append(hex(codePoint)).append(ESCAPE_END);
            }
        }
        return escaped.toString();
    }

    private static String hex(int codePoint) {
        StringBuilder digits = new StringBuilder();
        int value = codePoint;
        do {
            digits.append(HEX_DIGITS[value & NIBBLE_MASK]);
            value >>>= NIBBLE;
        } while (value != 0);
        return digits.reverse().toString();
    }
}
