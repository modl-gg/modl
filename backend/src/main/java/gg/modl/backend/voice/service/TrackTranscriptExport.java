package gg.modl.backend.voice.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public interface TrackTranscriptExport {
    Map<TrackKey, ExportedTranscript> transcripts(Collection<String> clipIds);

    record TrackKey(String clipId, int trackIndex) {
    }

    record ExportedTranscript(String provider, String model, @Nullable String language, List<Line> lines) {
        public ExportedTranscript {
            lines = List.copyOf(lines);
        }
    }

    record Line(long startMs, long endMs, String text, boolean lowConfidence) {
    }
}
