package gg.modl.backend.transcription.provider;

public record TranscriptionCapabilities(boolean segmentTimestamps, boolean speechProbability, boolean modelTranscriber,
                                        boolean trainsOnDataByDefault) {
}
