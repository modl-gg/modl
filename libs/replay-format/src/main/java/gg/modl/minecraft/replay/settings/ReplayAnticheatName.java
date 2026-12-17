package gg.modl.minecraft.replay.settings;

import org.jspecify.annotations.Nullable;

public final class ReplayAnticheatName {
    public static final int MAX_LENGTH = 32;
    public static final String DEFAULT = "Anti-cheat";

    private ReplayAnticheatName() {
    }

    public static boolean accepts(@Nullable String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        return !trimmed.isEmpty() && trimmed.length() <= MAX_LENGTH;
    }

    public static String orDefault(@Nullable String name) {
        return name != null && accepts(name) ? name.trim() : DEFAULT;
    }
}
