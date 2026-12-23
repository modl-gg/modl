package gg.modl.backend.voice.service;

import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface TrackTranscriptExport {
    Optional<ExportedTranscript> transcript(String clipId, int trackIndex);

    record ExportedTranscript(String provider, String model, @Nullable String language, List<Line> lines) {
        public ExportedTranscript {
            lines = List.copyOf(lines);
        }
    }

    record Line(long startMs, long endMs, String text, boolean lowConfidence) {
    }
}
