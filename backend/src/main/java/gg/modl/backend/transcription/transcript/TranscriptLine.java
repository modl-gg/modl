package gg.modl.backend.transcription.transcript;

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
}
