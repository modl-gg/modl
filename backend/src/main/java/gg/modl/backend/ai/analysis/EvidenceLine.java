package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AnalysisQuote;

public sealed interface EvidenceLine permits ChatLineEvidence, VoiceLineEvidence {
    String ref();

    long timeMs();

    String speakerHandle();

    String text();

    EvidenceSource source();

    AnalysisQuote quote(String quotedText);

    default boolean bySubject() {
        return SpeakerHandles.SUBJECT.equals(speakerHandle());
    }

    default boolean uncertain() {
        return false;
    }
}
