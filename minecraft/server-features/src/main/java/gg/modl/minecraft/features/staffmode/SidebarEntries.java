package gg.modl.minecraft.features.staffmode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class SidebarEntries {
    static final int MAX_LENGTH = 40;
    private static final String SEPARATOR = "\u00a7r";
    private static final char COLOR_CHAR = '\u00a7';

    private SidebarEntries() {
    }

    static List<String> of(List<ScoreboardContent.Line> lines) {
        List<String> entries = new ArrayList<>(lines.size());
        Set<String> taken = new HashSet<>();
        for (ScoreboardContent.Line line : lines) {
            String entry = unique(line.getText().legacyText(), taken);
            taken.add(entry);
            entries.add(entry);
        }
        return entries;
    }

    private static String unique(String rendered, Set<String> taken) {
        String candidate = truncated(rendered, MAX_LENGTH);
        StringBuilder suffix = new StringBuilder();
        while (taken.contains(candidate) && suffix.length() < MAX_LENGTH) {
            suffix.append(SEPARATOR);
            candidate = truncated(rendered, MAX_LENGTH - suffix.length()) + suffix;
        }
        return candidate;
    }

    private static String truncated(String text, int length) {
        if (text.length() <= length) return text;
        if (length > 0 && text.charAt(length - 1) == COLOR_CHAR) return text.substring(0, length - 1);
        return text.substring(0, length);
    }
}
