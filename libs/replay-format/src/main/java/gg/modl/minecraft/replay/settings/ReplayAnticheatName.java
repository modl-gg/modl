package gg.modl.minecraft.replay.settings;

import org.jspecify.annotations.Nullable;

public final class ReplayAnticheatName {
    public static final int MAX_LENGTH = 32;
    public static final String DEFAULT = "Anti-cheat";

    private ReplayAnticheatName() {
    }

    public static String normalized(@Nullable String name) {
        if (name == null) return "";
        int start = 0;
        int end = name.length();
        while (start < end && Character.isWhitespace(name.charAt(start))) start++;
        while (end > start && Character.isWhitespace(name.charAt(end - 1))) end--;
        return name.substring(start, end);
    }

    public static boolean accepts(@Nullable String name) {
        String normalized = normalized(name);
        return !normalized.isEmpty() && normalized.length() <= MAX_LENGTH;
    }

    public static String orDefault(@Nullable String name) {
        return accepts(name) ? normalized(name) : DEFAULT;
    }
}
