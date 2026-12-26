package gg.modl.minecraft.api;

public final class TextCut {
    private static final String ELLIPSIS = "...";

    private TextCut() {
    }

    public static String cut(String text, int maxLength) {
        if (maxLength < 0) throw new IllegalArgumentException("maxLength must not be negative");
        if (text.length() <= maxLength) return text;
        int end = maxLength;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }

    public static String cutWithEllipsis(String text, int maxLength) {
        if (text.length() <= maxLength) return text;
        return cut(text, maxLength - ELLIPSIS.length()) + ELLIPSIS;
    }
}
