package gg.modl.backend.transcription.transcript;

import gg.modl.backend.infrastructure.util.DigestUtils;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public record TranscriptLine(
    int index,
    long startMs,
    long endMs,
    String text,
    @Nullable Double noSpeechProbability,
    boolean lowConfidence,
    boolean mostlyHintTerms
) {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int KEY_LENGTH = 24;

    public String key() {
        String normalized = WHITESPACE.matcher(text.strip()).replaceAll(" ").toLowerCase(Locale.ROOT);
        return DigestUtils.sha256Hex(startMs + "\n" + normalized).substring(0, KEY_LENGTH);
    }
}
