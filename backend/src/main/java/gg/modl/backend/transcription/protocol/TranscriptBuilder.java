package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.content.CappedText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

final class TranscriptBuilder {
    private final long durationMs;
    private final List<TranscriptSegments.Segment> segments = new ArrayList<>();
    private boolean segmented = true;

    TranscriptBuilder(long durationMs) {
        this.durationMs = durationMs;
    }

    TranscriptBuilder add(double startSeconds, double endSeconds, @Nullable String text, TranscriptSegments.Scores scores)
        throws AiCallFailedException {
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
        segments.add(new TranscriptSegments.Segment(start, end, CappedText.of(cleaned, TranscriptSegments.MAX_SEGMENT_CHARS), scores));
        return this;
    }

    TranscriptBuilder whole(@Nullable String text) throws AiCallFailedException {
        segmented = false;
        return add(0, durationMs / 1000.0, text, TranscriptSegments.Scores.NONE);
    }

    boolean empty() {
        return segments.isEmpty();
    }

    TranscriptSegments build(@Nullable String language) {
        return new TranscriptSegments(segments, language(language), segmented);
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
    private static String language(@Nullable String language) {
        if (language == null || language.isBlank()) {
            return null;
        }
        String trimmed = language.strip().toLowerCase(Locale.ROOT);
        return trimmed.length() > TranscriptSegments.MAX_LANGUAGE_CHARS ? null : trimmed;
    }
}
