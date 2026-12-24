package gg.modl.backend.voice.settings;

import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoiceSettings;

public final class VoiceSettingsProtos {
    private VoiceSettingsProtos() {
    }

    public static VoiceSettings toServers(VersionedSettings<VoiceChatSettings> versioned, boolean liveVoiceActive) {
        VoiceChatSettings settings = versioned.data();
        return VoiceSettings.newBuilder()
            .setVersion(versioned.version())
            .setEvidenceEnabled(settings.evidenceEnabled())
            .setBufferEveryone(settings.bufferEveryone())
            .setWindowSeconds(settings.windowSeconds())
            .setMemoryShareMb(settings.memoryShareMb())
            .setClipSeconds(settings.clipSeconds())
            .setContextSpeakers(toProto(settings.contextSpeakers()))
            .setMaxContextSpeakers(settings.maxContextSpeakers())
            .setProcessingActive(settings.evidenceEnabled() || liveVoiceActive)
            .build();
    }

    public static VoiceContextPolicy toProto(VoiceContextSpeakers speakers) {
        return switch (speakers) {
            case TARGET_ONLY -> VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_ONLY;
            case TARGET_AND_CONVERSATION -> VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION;
        };
    }
}
