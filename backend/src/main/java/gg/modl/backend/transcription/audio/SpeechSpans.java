package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import java.util.List;

public final class SpeechSpans {
    private SpeechSpans() {
    }

    public static List<TimeSpan> merged(List<TimeSpan> spans) {
        return List.copyOf(SpeechOnlyTrackWriter.merged(spans.stream().filter(span -> span.durationMs() > 0).toList()));
    }

    public static long totalMs(List<TimeSpan> spans) {
        return spans.stream().mapToLong(TimeSpan::durationMs).sum();
    }
}
