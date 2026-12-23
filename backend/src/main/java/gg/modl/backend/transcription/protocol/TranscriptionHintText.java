package gg.modl.backend.transcription.protocol;

import java.util.List;

final class TranscriptionHintText {
    static final int PROMPT_CHARS = 800;

    private TranscriptionHintText() {
    }

    static String prompt(List<String> hints) {
        StringBuilder prompt = new StringBuilder();
        for (String hint : hints) {
            int needed = prompt.isEmpty() ? hint.length() : hint.length() + 2;
            if (prompt.length() + needed > PROMPT_CHARS) {
                break;
            }
            if (!prompt.isEmpty()) {
                prompt.append(", ");
            }
            prompt.append(hint);
        }
        return prompt.toString();
    }

    static List<String> limited(List<String> hints, int count) {
        return hints.size() <= count ? hints : hints.subList(0, count);
    }
}
