package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.TimeSpan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class SpeechSpans {
    private SpeechSpans() {
    }

    public static List<TimeSpan> merged(List<TimeSpan> spans) {
        List<TimeSpan> sorted = new ArrayList<>(spans.stream().filter(span -> span.durationMs() > 0).toList());
        sorted.sort(Comparator.comparingLong(TimeSpan::startMs).thenComparingLong(TimeSpan::endMs));
        List<TimeSpan> merged = new ArrayList<>(sorted.size());
        for (TimeSpan span : sorted) {
            int last = merged.size() - 1;
            if (last >= 0 && span.startMs() <= merged.get(last).endMs()) {
                TimeSpan previous = merged.get(last);
                merged.set(last, new TimeSpan(previous.startMs(), Math.max(previous.endMs(), span.endMs())));
            } else {
                merged.add(span);
            }
        }
        return List.copyOf(merged);
    }

    public static long totalMs(List<TimeSpan> spans) {
        return spans.stream().mapToLong(TimeSpan::durationMs).sum();
    }
}
