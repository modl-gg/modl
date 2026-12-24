package gg.modl.backend.transcription.job;

public record ClipTranscribed(String clipId, int trackIndex, boolean producedLines) {
}
