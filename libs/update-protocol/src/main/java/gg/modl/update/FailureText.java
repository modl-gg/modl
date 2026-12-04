package gg.modl.update;

import org.jspecify.annotations.Nullable;

public final class FailureText {
    public static final int MAX_LENGTH = 1000;

    private FailureText() {
    }

    static @Nullable String bound(@Nullable String text) {
        if (text == null || text.length() <= MAX_LENGTH) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH;
        return text.substring(0, end);
    }
}
