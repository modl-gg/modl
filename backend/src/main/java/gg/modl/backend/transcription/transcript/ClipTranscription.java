package gg.modl.backend.transcription.transcript;

import gg.modl.backend.transcription.job.TranscriptionJob;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record ClipTranscription(String clipId, List<VoiceTranscript> transcripts, List<TranscriptionJob> jobs) {
    public ClipTranscription {
        transcripts = List.copyOf(transcripts);
        jobs = List.copyOf(jobs);
    }

    public static ClipTranscription none(String clipId) {
        return new ClipTranscription(clipId, List.of(), List.of());
    }

    public TrackTranscriptState state(int trackIndex) {
        TranscriptionJob job = jobsByTrack().get(trackIndex);
        return TrackTranscriptState.of(job, transcript(trackIndex).isPresent());
    }

    public Optional<VoiceTranscript> transcript(int trackIndex) {
        return transcripts.stream().filter(transcript -> transcript.trackIndex() == trackIndex).findFirst();
    }

    public boolean pending() {
        return jobs.stream().anyMatch(job -> !job.status().settled());
    }

    private Map<Integer, TranscriptionJob> jobsByTrack() {
        Map<Integer, TranscriptionJob> byTrack = new HashMap<>();
        jobs.forEach(job -> byTrack.put(job.trackIndex(), job));
        return byTrack;
    }
}
