package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.recording.VoicePolicy;
import lombok.Value;

@Value
final class VoiceEvidenceSettings {
    static final long MEBIBYTE = 1024L * 1024L;
    static final int LIVE_WINDOW_SECONDS = 60;
    static final VoiceEvidenceSettings OFF = new VoiceEvidenceSettings(false, false, VoicePolicy.MIN_WINDOW_SECONDS, 0L,
            0, false, 0);

    boolean evidenceEnabled;
    boolean bufferEveryone;
    int windowSeconds;
    long memoryShareBytes;
    int clipSeconds;
    boolean conversation;
    int maxContextSpeakers;

    static VoiceEvidenceSettings of(VoiceSettings settings) {
        if (!settings.getEvidenceEnabled() || !complete(settings)) return OFF;
        int window = settings.getWindowSeconds();
        return new VoiceEvidenceSettings(true, settings.getBufferEveryone(), window,
                settings.getMemoryShareMb() * MEBIBYTE, Math.min(settings.getClipSeconds(), window),
                settings.getContextSpeakers() == VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION,
                settings.getMaxContextSpeakers());
    }

    static VoiceEvidenceSettings liveOnly(VoiceSettings settings) {
        if (settings.getMemoryShareMb() <= 0) return OFF;
        return new VoiceEvidenceSettings(false, false, LIVE_WINDOW_SECONDS, settings.getMemoryShareMb() * MEBIBYTE, 0, false, 0);
    }

    private static boolean complete(VoiceSettings settings) {
        return settings.getWindowSeconds() > 0 && settings.getClipSeconds() > 0 && settings.getMaxContextSpeakers() > 0
                && settings.getMemoryShareMb() > 0;
    }

    VoicePolicy policy() {
        return VoicePolicy.builder()
                .evidenceEnabled(evidenceEnabled)
                .bufferEveryone(bufferEveryone)
                .windowSeconds(windowSeconds)
                .build();
    }
}
