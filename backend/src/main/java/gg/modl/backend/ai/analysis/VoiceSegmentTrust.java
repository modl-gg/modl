package gg.modl.backend.ai.analysis;

import org.jspecify.annotations.Nullable;

public record VoiceSegmentTrust(
    boolean fullTrustUpload,
    boolean segmentTimestamps,
    boolean speechProbability,
    boolean modelTranscriber,
    @Nullable Double noSpeechProbability,
    boolean lowConfidenceLine,
    boolean mostlyHintTerms
) {
    static final double ACTION_NO_SPEECH_CEILING = 0.5;

    public boolean lowConfidence() {
        return lowConfidenceLine || modelTranscriber || !speechProbability;
    }

    public boolean supportsAutomatedAction() {
        return fullTrustUpload
            && segmentTimestamps
            && speechProbability
            && !modelTranscriber
            && noSpeechProbability != null
            && noSpeechProbability < ACTION_NO_SPEECH_CEILING
            && !mostlyHintTerms;
    }
}
