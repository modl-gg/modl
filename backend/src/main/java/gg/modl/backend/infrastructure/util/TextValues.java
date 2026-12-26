package gg.modl.backend.infrastructure.util;

import org.jspecify.annotations.Nullable;

public final class TextValues {
    private TextValues() {
    }

    public static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public static @Nullable String trimmedOrNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
