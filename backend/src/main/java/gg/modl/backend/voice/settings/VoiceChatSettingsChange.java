package gg.modl.backend.voice.settings;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder
public record VoiceChatSettingsChange(
    @Nullable VoiceMutesMode voiceMutes,
    @Nullable Boolean evidenceEnabled,
    @Nullable Boolean bufferEveryone,
    @Nullable Integer windowSeconds,
    @Nullable VoiceContextSpeakers contextSpeakers,
    @Nullable Integer maxContextSpeakers,
    @Nullable Integer memoryShareMb,
    @Nullable Integer clipSeconds,
    @Nullable String privacyContact,
    @Nullable Integer evidenceAcknowledgementRevision
) {
    VoiceChatSettings appliedTo(VoiceChatSettings current, @Nullable VoiceEvidenceAcknowledgement acknowledgement,
                                long now) {
        return new VoiceChatSettings(
            voiceMutes != null ? voiceMutes : current.voiceMutes(),
            evidenceEnabled != null ? evidenceEnabled : current.evidenceEnabled(),
            bufferEveryone != null ? bufferEveryone : current.bufferEveryone(),
            windowSeconds != null ? windowSeconds : current.windowSeconds(),
            contextSpeakers != null ? contextSpeakers : current.contextSpeakers(),
            maxContextSpeakers != null ? maxContextSpeakers : current.maxContextSpeakers(),
            memoryShareMb != null ? memoryShareMb : current.memoryShareMb(),
            clipSeconds != null ? clipSeconds : current.clipSeconds(),
            privacyContact != null ? privacyContact : current.privacyContact(),
            evidenceEnabled != null ? Long.valueOf(now) : current.evidenceChoiceMadeAt(),
            acknowledgement != null ? acknowledgement : current.evidenceAcknowledgement());
    }

    boolean acknowledgesEvidence() {
        return evidenceAcknowledgementRevision != null;
    }
}
