package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

final class TranscriptBuilder {
    private final long durationMs;
    private final List<TranscriptSegments.Segment> segments = new ArrayList<>();

    TranscriptBuilder(long durationMs) {
        this.durationMs = durationMs;
    }

    TranscriptBuilder add(double startSeconds, double endSeconds, @Nullable String text, @Nullable Double noSpeechProb,
                          @Nullable Double avgLogProb) throws AiCallFailedException {
        if (text == null) {
            return this;
        }
        String cleaned = text.strip();
        if (cleaned.isEmpty()) {
            return this;
        }
        if (segments.size() >= TranscriptSegments.MAX_SEGMENTS || !Double.isFinite(startSeconds) || !Double.isFinite(endSeconds)) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        long limit = durationMs + 1_000;
        long start = clamp(Math.round(startSeconds * 1000), limit);
        long end = Math.max(start, clamp(Math.round(endSeconds * 1000), limit));
        String bounded = cleaned.length() > TranscriptSegments.MAX_SEGMENT_CHARS
            ? cleaned.substring(0, TranscriptSegments.MAX_SEGMENT_CHARS) : cleaned;
        segments.add(new TranscriptSegments.Segment(start, end, bounded, probability(noSpeechProb), finite(avgLogProb)));
        return this;
    }

    TranscriptBuilder whole(@Nullable String text) throws AiCallFailedException {
        return add(0, durationMs / 1000.0, text, null, null);
    }

    boolean empty() {
        return segments.isEmpty();
    }

    TranscriptSegments build(@Nullable String language) {
        return new TranscriptSegments(segments, language(language));
    }

    static double seconds(JsonNode node) {
        return node.isNumber() ? node.doubleValue() : Double.NaN;
    }

    @Nullable
    static Double optionalNumber(JsonNode node) {
        return node.isNumber() ? node.doubleValue() : null;
    }

    private static long clamp(long value, long limit) {
        return Math.max(0, Math.min(value, limit));
    }

    @Nullable
    private static Double probability(@Nullable Double value) {
        return value == null || !Double.isFinite(value) ? null : Math.max(0, Math.min(1, value));
    }

    @Nullable
    private static Double finite(@Nullable Double value) {
        return value == null || !Double.isFinite(value) ? null : value;
    }

    @Nullable
    private static String language(@Nullable String language) {
        if (language == null || language.isBlank()) {
            return null;
        }
        String trimmed = language.strip().toLowerCase(Locale.ROOT);
        return trimmed.length() > TranscriptSegments.MAX_LANGUAGE_CHARS ? null : trimmed;
    }
}
