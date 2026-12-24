package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record SpeechTranscript(
    String provider,
    String model,
    @Nullable String language,
    boolean segmentTimestamps,
    boolean speechProbability,
    boolean modelTranscriber,
    List<TranscriptLine> lines
) {
    public SpeechTranscript {
        lines = List.copyOf(lines);
    }

    public VoiceTranscript onClip(String clipId, int trackIndex, boolean fullTrack, Instant now) {
        return new VoiceTranscript(clipId, trackIndex, provider, model, language, segmentTimestamps, speechProbability,
            modelTranscriber, fullTrack, lines, now);
    }
}
