package gg.modl.backend.punishment.type;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum CustomPunishmentCategory {
    SOCIAL("Social"),
    GAMEPLAY("Gameplay");

    private final String storedName;

    CustomPunishmentCategory(String storedName) {
        this.storedName = storedName;
    }

    public String storedName() {
        return storedName;
    }

    public static Optional<CustomPunishmentCategory> of(@Nullable String category) {
        return Arrays.stream(values())
            .filter(value -> value.storedName.equalsIgnoreCase(category))
            .findFirst();
    }
}
