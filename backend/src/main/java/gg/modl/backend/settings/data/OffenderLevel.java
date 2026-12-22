package gg.modl.backend.settings.data;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum OffenderLevel {
    FIRST("first", "Low"),
    MEDIUM("medium", "Medium"),
    HABITUAL("habitual", "Habitual");

    private final String storedName;
    private final String displayName;

    OffenderLevel(String storedName, String displayName) {
        this.storedName = storedName;
        this.displayName = displayName;
    }

    public String storedName() {
        return storedName;
    }

    public String displayName() {
        return displayName;
    }

    public String statusName() {
        return displayName.toLowerCase(Locale.ROOT);
    }

    public static Optional<OffenderLevel> parse(@Nullable Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        return Arrays.stream(values())
            .filter(level -> level.storedName.equalsIgnoreCase(text) || level.displayName.equalsIgnoreCase(text))
            .findFirst();
    }
}
