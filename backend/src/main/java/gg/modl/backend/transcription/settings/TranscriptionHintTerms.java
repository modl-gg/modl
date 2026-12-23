package gg.modl.backend.transcription.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class TranscriptionHintTerms {
    public static final String INVALID = "TRANSCRIPTION_HINT_TERMS_INVALID";
    public static final int MAX_TERMS = 100;
    public static final int MAX_TERM_LENGTH = 32;

    private TranscriptionHintTerms() {
    }

    public static List<String> validated(List<String> terms) {
        Set<String> seen = new LinkedHashSet<>();
        Set<String> folded = new LinkedHashSet<>();
        for (String raw : terms) {
            String term = raw.strip();
            if (term.isEmpty() || term.codePointCount(0, term.length()) > MAX_TERM_LENGTH || term.chars().anyMatch(Character::isISOControl)) {
                throw invalid();
            }
            if (folded.add(term.toLowerCase(Locale.ROOT))) {
                seen.add(term);
            }
        }
        if (seen.size() > MAX_TERMS) {
            throw invalid();
        }
        return List.copyOf(seen);
    }

    private static ValidationException invalid() {
        return new ValidationException("Enter up to 100 hint terms of at most 32 characters", INVALID);
    }
}
