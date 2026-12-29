package gg.modl.backend.punishment.enforcement;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum OffenderLevel {
    FIRST("first", "low", "Low"),
    MEDIUM("medium", "medium", "Medium"),
    HABITUAL("habitual", "habitual", "Habitual");

    private final String storedName;
    private final String statusName;
    private final String displayName;

    OffenderLevel(String storedName, String statusName, String displayName) {
        this.storedName = storedName;
        this.statusName = statusName;
        this.displayName = displayName;
    }

    public String storedName() {
        return storedName;
    }

    public String statusName() {
        return statusName;
    }

    public String displayName() {
        return displayName;
    }

    public static Optional<OffenderLevel> parse(@Nullable Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        return Arrays.stream(values())
            .filter(level -> level.storedName.equalsIgnoreCase(text) || level.statusName.equalsIgnoreCase(text))
            .findFirst();
    }
}
