package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import java.util.ArrayList;
import java.util.List;

public final class ProviderSplit {
    private ProviderSplit() {
    }

    public static List<List<TimeSpan>> split(List<TimeSpan> spans, long maxRequestMs) {
        if (maxRequestMs <= 0) {
            throw new IllegalArgumentException("A provider limit must be positive");
        }
        List<List<TimeSpan>> groups = new ArrayList<>();
        List<TimeSpan> current = new ArrayList<>();
        long currentMs = 0;
        for (TimeSpan span : pieces(SpeechSpans.merged(spans), maxRequestMs)) {
            long added = current.isEmpty() ? span.durationMs() : SpeechOnlyTrackWriter.JOIN_MS + span.durationMs();
            if (!current.isEmpty() && currentMs + added > maxRequestMs) {
                groups.add(List.copyOf(current));
                current.clear();
                currentMs = 0;
                added = span.durationMs();
            }
            current.add(span);
            currentMs += added;
        }
        if (!current.isEmpty()) {
            groups.add(List.copyOf(current));
        }
        return List.copyOf(groups);
    }

    public static long requestMs(List<TimeSpan> spans) {
        long total = 0;
        for (TimeSpan span : spans) {
            total += span.durationMs();
        }
        return spans.isEmpty() ? 0 : total + (long) SpeechOnlyTrackWriter.JOIN_MS * (spans.size() - 1);
    }

    private static List<TimeSpan> pieces(List<TimeSpan> spans, long maxRequestMs) {
        List<TimeSpan> pieces = new ArrayList<>(spans.size());
        for (TimeSpan span : spans) {
            for (long start = span.startMs(); start < span.endMs(); start += maxRequestMs) {
                pieces.add(new TimeSpan(start, Math.min(span.endMs(), start + maxRequestMs)));
            }
        }
        return pieces;
    }
}
