package gg.modl.backend.player.data.punishment;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class GeneratedNotes {
    private static final String EVIDENCE_ADDED = "added evidence";
    private static final List<Pattern> WHOLE_TEXTS = List.of(
        Pattern.compile("pardoned punishment"),
        Pattern.compile(EVIDENCE_ADDED),
        Pattern.compile("uploaded \\d+ evidence file\\(s\\)"),
        Pattern.compile("changed duration to .+"),
        Pattern.compile("opened appeal \\(#.+\\)"));
    private static final List<String> LEGACY_PREFIXES = List.of("issued ", "enabled ", "disabled ");

    private GeneratedNotes() {
    }

    public static String evidenceAdded() {
        return EVIDENCE_ADDED;
    }

    public static String evidenceUploaded(int count) {
        return "uploaded " + count + " evidence file(s)";
    }

    public static String appealOpened(String ticketId) {
        return "opened appeal (#" + ticketId + ")";
    }

    public static boolean isGenerated(String note) {
        String text = note.trim().toLowerCase(Locale.ROOT);
        return WHOLE_TEXTS.stream().anyMatch(pattern -> pattern.matcher(text).matches())
            || LEGACY_PREFIXES.stream().anyMatch(text::startsWith);
    }
}
