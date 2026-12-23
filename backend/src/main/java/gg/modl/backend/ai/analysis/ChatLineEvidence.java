package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AnalysisQuote;

public record ChatLineEvidence(String ref, int lineIndex, long timeMs, String speakerHandle, String text) implements EvidenceLine {
    @Override
    public EvidenceSource source() {
        return EvidenceSource.CHAT;
    }

    @Override
    public AnalysisQuote quote(String quotedText) {
        return new AnalysisQuote.ChatQuote(lineIndex, quotedText);
    }
}
