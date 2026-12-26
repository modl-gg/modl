package gg.modl.backend.transcription.provider;

public record TranscriptionCapabilities(boolean segmentTimestamps, boolean speechProbability, boolean modelTranscriber,
                                        boolean trainsOnDataByDefault) {
    public TranscriptionCapabilities observedIn(boolean segmented, boolean scored) {
        return new TranscriptionCapabilities(segmentTimestamps && segmented, speechProbability && scored, modelTranscriber,
            trainsOnDataByDefault);
    }
}
