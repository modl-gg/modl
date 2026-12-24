package gg.modl.backend.transcription.job;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public final class TranscriptionHints {
    public static final int MAX_HINTS = 120;
    static final int MAX_HINT_CHARS = 64;

    private TranscriptionHints() {
    }

    public static List<String> of(Collection<String> speakerNames, String serverName, Collection<String> hintTerms,
                                  Predicate<String> ruleTerm) {
        Map<String, String> hints = new LinkedHashMap<>();
        List<String> candidates = new ArrayList<>(speakerNames);
        candidates.add(serverName);
        candidates.addAll(hintTerms);
        for (String candidate : candidates) {
            String hint = candidate.strip();
            String key = HintTokens.normalized(hint);
            if (hint.isEmpty() || key.isEmpty() || hint.length() > MAX_HINT_CHARS || hints.containsKey(key) || ruleTerm.test(hint)) {
                continue;
            }
            hints.put(key, hint);
            if (hints.size() == MAX_HINTS) {
                break;
            }
        }
        return List.copyOf(hints.values());
    }
}
