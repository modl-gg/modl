package gg.modl.backend.transcription.protocol;

import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public record TranscriptSegments(List<Segment> segments, @Nullable String language) {
    public static final int MAX_SEGMENTS = 4_096;
    public static final int MAX_SEGMENT_CHARS = 2_000;
    public static final int MAX_LANGUAGE_CHARS = 32;

    public TranscriptSegments {
        segments = List.copyOf(segments);
    }

    public String text() {
        return segments.stream().map(Segment::text).collect(Collectors.joining(" "));
    }

    public record Segment(long startMs, long endMs, String text, @Nullable Double noSpeechProb, @Nullable Double avgLogProb) {
        @Override
        public String toString() {
            return "Segment[" + startMs + ".." + endMs + ", " + text.length() + " chars]";
        }
    }

    @Override
    public String toString() {
        return "TranscriptSegments[" + segments.size() + " segments, language=" + language + "]";
    }
}
