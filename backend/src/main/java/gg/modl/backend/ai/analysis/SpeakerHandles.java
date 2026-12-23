package gg.modl.backend.ai.analysis;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class SpeakerHandles {
    public static final String SUBJECT = "P1";
    static final String UNKNOWN = "P0";
    private static final String PREFIX = "P";
    private static final int FIRST_OTHER = 2;

    @Nullable
    private final String subjectKey;
    private final Map<String, String> assigned = new HashMap<>();

    private SpeakerHandles(@Nullable String subjectKey) {
        this.subjectKey = subjectKey;
    }

    public static SpeakerHandles forSubject(@Nullable String subjectName) {
        return new SpeakerHandles(key(subjectName));
    }

    public String handleOf(@Nullable String speakerName) {
        String key = key(speakerName);
        if (key == null) {
            return UNKNOWN;
        }
        if (key.equals(subjectKey)) {
            return SUBJECT;
        }
        return assigned.computeIfAbsent(key, ignored -> PREFIX + (assigned.size() + FIRST_OTHER));
    }

    @Nullable
    private static String key(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return name.strip().toLowerCase(Locale.ROOT);
    }
}
