package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceContextPolicy;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.recording.VoicePolicy;
import lombok.Value;

@Value
final class VoiceEvidenceSettings {
    static final long MEBIBYTE = 1024L * 1024L;
    static final int DEFAULT_CLIP_SECONDS = 60;
    static final int DEFAULT_WINDOW_SECONDS = 120;
    static final int DEFAULT_CONTEXT_SPEAKERS = 4;
    static final VoiceEvidenceSettings OFF = new VoiceEvidenceSettings(false, false, DEFAULT_WINDOW_SECONDS, 0L,
            DEFAULT_CLIP_SECONDS, false, DEFAULT_CONTEXT_SPEAKERS);

    boolean evidenceEnabled;
    boolean bufferEveryone;
    int windowSeconds;
    long memoryShareBytes;
    int clipSeconds;
    boolean conversation;
    int maxContextSpeakers;

    static VoiceEvidenceSettings of(VoiceSettings settings) {
        int window = settings.getWindowSeconds() == 0 ? DEFAULT_WINDOW_SECONDS : settings.getWindowSeconds();
        int clip = settings.getClipSeconds() == 0 ? DEFAULT_CLIP_SECONDS : Math.min(settings.getClipSeconds(), window);
        int context = settings.getMaxContextSpeakers() == 0 ? DEFAULT_CONTEXT_SPEAKERS : settings.getMaxContextSpeakers();
        boolean enabled = settings.getEvidenceEnabled();
        return new VoiceEvidenceSettings(enabled, settings.getBufferEveryone(), window,
                enabled ? settings.getMemoryShareMb() * MEBIBYTE : 0L, clip,
                settings.getContextSpeakers() == VoiceContextPolicy.VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION, context);
    }

    VoicePolicy policy() {
        return VoicePolicy.builder()
                .evidenceEnabled(evidenceEnabled)
                .bufferEveryone(bufferEveryone)
                .windowSeconds(windowSeconds)
                .build();
    }
}
