package gg.modl.backend.transcription.protocol;

import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public record TranscriptSegments(List<Segment> segments, @Nullable String language, boolean segmented) {
    public static final int MAX_SEGMENTS = 4_096;
    public static final int MAX_SEGMENT_CHARS = 2_000;
    public static final int MAX_LANGUAGE_CHARS = 32;

    public TranscriptSegments {
        segments = List.copyOf(segments);
    }

    public boolean scored() {
        return segments.stream().anyMatch(segment -> segment.noSpeechProb() != null);
    }

    public String text() {
        return segments.stream().map(Segment::text).collect(Collectors.joining(" "));
    }

    public record Segment(long startMs, long endMs, String text, Scores scores) {
        @Nullable
        public Double noSpeechProb() {
            return scores.noSpeechProb();
        }

        @Nullable
        public Double avgLogProb() {
            return scores.avgLogProb();
        }

        @Nullable
        public Double confidence() {
            return scores.confidence();
        }

        @Override
        public String toString() {
            return "Segment[" + startMs + ".." + endMs + ", " + text.length() + " chars]";
        }
    }

    public record Scores(@Nullable Double noSpeechProb, @Nullable Double avgLogProb, @Nullable Double confidence) {
        public static final Scores NONE = new Scores(null, null, null);

        public Scores {
            noSpeechProb = probability(noSpeechProb);
            avgLogProb = avgLogProb == null || !Double.isFinite(avgLogProb) ? null : avgLogProb;
            confidence = probability(confidence);
        }

        public static Scores whisper(@Nullable Double noSpeechProb, @Nullable Double avgLogProb) {
            return new Scores(noSpeechProb, avgLogProb, null);
        }

        public static Scores confidence(@Nullable Double confidence) {
            return new Scores(null, null, confidence);
        }

        @Nullable
        private static Double probability(@Nullable Double value) {
            return value == null || !Double.isFinite(value) ? null : Math.max(0, Math.min(1, value));
        }
    }

    @Override
    public String toString() {
        return "TranscriptSegments[" + segments.size() + " segments, language=" + language + "]";
    }
}
