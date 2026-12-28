package gg.modl.minecraft.core.chat.live;

final class DecoratedMessage {
    private DecoratedMessage() {
    }

    static boolean keeps(String original, String delivered) {
        if (original.isEmpty()) return delivered.isEmpty();
        for (int at = delivered.indexOf(original); at >= 0; at = delivered.indexOf(original, at + 1)) {
            if (standsAlone(delivered, at, at + original.length())) return true;
        }
        return false;
    }

    private static boolean standsAlone(String text, int start, int end) {
        boolean openBefore = start == 0 || !joins(text.codePointBefore(start), text.codePointAt(start));
        boolean openAfter = end == text.length() || !joins(text.codePointBefore(end), text.codePointAt(end));
        return openBefore && openAfter;
    }

    private static boolean joins(int left, int right) {
        return Character.isLetterOrDigit(left) && Character.isLetterOrDigit(right);
    }
}
