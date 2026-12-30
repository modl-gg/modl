package gg.modl.backend.screening.settings;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum ScreeningKind {
    NONE(null),
    MODERATION_API("moderation-api"),
    GUARD_MODEL("guard-model"),
    AI_MODEL("ai-model");

    @Nullable
    private final String providerId;

    ScreeningKind(@Nullable String providerId) {
        this.providerId = providerId;
    }

    public Optional<String> providerId() {
        return Optional.ofNullable(providerId);
    }

    public static ScreeningKind ofProvider(@Nullable String providerId) {
        for (ScreeningKind kind : values()) {
            if (kind.providerId != null && kind.providerId.equals(providerId)) {
                return kind;
            }
        }
        return NONE;
    }
}
