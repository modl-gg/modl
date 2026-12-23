package gg.modl.backend.screening.settings;

import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum ScreeningKind {
    NONE,
    MODERATION_API,
    GUARD_MODEL;

    public static Optional<ScreeningKind> parse(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = value.strip().replace('-', '_').toUpperCase(Locale.ROOT);
        for (ScreeningKind kind : values()) {
            if (kind.name().equals(normalized)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
