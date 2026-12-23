package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AnalysisQuote;

public record VoiceLineEvidence(
    String ref,
    String clipId,
    String speakerUuid,
    int segmentIndex,
    long startMs,
    long endMs,
    String speakerHandle,
    String text,
    VoiceSegmentTrust trust
) implements EvidenceLine {
    @Override
    public long timeMs() {
        return startMs;
    }

    @Override
    public EvidenceSource source() {
        return EvidenceSource.VOICE;
    }

    @Override
    public AnalysisQuote quote(String quotedText) {
        return new AnalysisQuote.VoiceQuote(clipId, speakerUuid, segmentIndex);
    }

    @Override
    public boolean uncertain() {
        return trust.lowConfidence();
    }

    public boolean modelTranscript() {
        return trust.modelTranscriber();
    }
}
