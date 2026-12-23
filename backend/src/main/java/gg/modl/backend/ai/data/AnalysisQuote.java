package gg.modl.backend.ai.data;

public sealed interface AnalysisQuote {
    record ChatQuote(int lineIndex, String text) implements AnalysisQuote {
    }

    record VoiceQuote(String clipId, int trackIndex, int segmentIndex) implements AnalysisQuote {
    }
}
