package gg.modl.backend.transcription.job;

public record LiveTranscription(SpeechTranscript transcript, long billedSeconds) {
}
