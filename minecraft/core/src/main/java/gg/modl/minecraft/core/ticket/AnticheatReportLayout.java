package gg.modl.minecraft.core.ticket;

import org.jspecify.annotations.Nullable;

public final class AnticheatReportLayout {
    public static final String HEADER = "Automated anticheat report.";
    private static final String PLAYER_LABEL = "Player:", TRIGGER_LABEL = "Trigger:";
    private static final String BOLD = "**", PARAGRAPH = "\n\n";

    private AnticheatReportLayout() {
    }

    public static String head(String player, String trigger) {
        return bold(HEADER) + PARAGRAPH
                + bold(PLAYER_LABEL) + " " + player + PARAGRAPH
                + bold(TRIGGER_LABEL) + " " + trigger + PARAGRAPH;
    }

    public static @Nullable String triggerLine(@Nullable String content) {
        if (content == null) return null;
        String[] lines = content.split("\n");
        int first = firstNonEmpty(lines);
        if (first < 0 || !bold(HEADER).equals(lines[first].trim())) return null;
        String prefix = bold(TRIGGER_LABEL) + " ";
        for (int i = first + 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.startsWith(prefix)) return TRIGGER_LABEL + " " + line.substring(prefix.length()).trim();
        }
        return null;
    }

    private static int firstNonEmpty(String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].trim().isEmpty()) return i;
        }
        return -1;
    }

    private static String bold(String text) {
        return BOLD + text + BOLD;
    }
}
