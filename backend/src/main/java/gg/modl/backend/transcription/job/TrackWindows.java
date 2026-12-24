package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.voice.format.TimeSpan;
import java.util.ArrayList;
import java.util.List;

public final class TrackWindows {
    public static final long CONTEXT_MARGIN_MS = 5_000;

    private TrackWindows() {
    }

    public static List<TimeSpan> speech(VoiceTrack track) {
        List<TimeSpan> spans = new ArrayList<>(track.getSpansCount());
        for (VoiceSpan span : track.getSpansList()) {
            if (span.getEndMs() > span.getStartMs()) {
                spans.add(new TimeSpan(span.getStartMs(), span.getEndMs()));
            }
        }
        return SpeechSpans.merged(spans);
    }

    public static List<TimeSpan> nearTargetSpeech(VoiceTrack context, List<TranscriptLine> targetLines, long clipDurationMs) {
        List<TimeSpan> windows = new ArrayList<>(targetLines.size());
        for (TranscriptLine line : targetLines) {
            long start = Math.max(0, line.startMs() - CONTEXT_MARGIN_MS);
            long end = Math.min(clipDurationMs, Math.max(line.startMs(), line.endMs()) + CONTEXT_MARGIN_MS);
            if (end > start) {
                windows.add(new TimeSpan(start, end));
            }
        }
        return intersect(speech(context), SpeechSpans.merged(windows));
    }

    static List<TimeSpan> intersect(List<TimeSpan> spans, List<TimeSpan> windows) {
        List<TimeSpan> kept = new ArrayList<>();
        for (TimeSpan span : spans) {
            for (TimeSpan window : windows) {
                if (span.overlaps(window.startMs(), window.endMs())) {
                    kept.add(span.clip(window.startMs(), window.endMs()));
                }
            }
        }
        return SpeechSpans.merged(kept);
    }
}
