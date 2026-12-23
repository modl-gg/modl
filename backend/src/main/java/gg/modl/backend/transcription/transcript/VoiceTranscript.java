package gg.modl.backend.transcription.transcript;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record VoiceTranscript(
    String clipId,
    int trackIndex,
    String provider,
    String model,
    @Nullable String language,
    boolean segmentTimestamps,
    boolean speechProbability,
    boolean modelTranscriber,
    boolean fullTrack,
    List<TranscriptLine> lines,
    Instant createdAt
) {
    public VoiceTranscript {
        lines = List.copyOf(lines);
    }

    public Optional<TranscriptLine> line(int index) {
        return lines.stream().filter(line -> line.index() == index).findFirst();
    }

    public VoiceTranscript onTrack(int newTrackIndex) {
        return new VoiceTranscript(clipId, newTrackIndex, provider, model, language, segmentTimestamps, speechProbability,
            modelTranscriber, fullTrack, lines, createdAt);
    }
}
