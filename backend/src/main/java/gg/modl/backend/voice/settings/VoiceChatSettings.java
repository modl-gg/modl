package gg.modl.backend.voice.settings;

import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.voice.settings.VoiceNumberSetting;
import org.jspecify.annotations.Nullable;

public record VoiceChatSettings(
    VoiceMutesMode voiceMutes,
    boolean evidenceEnabled,
    boolean bufferEveryone,
    int windowSeconds,
    VoiceContextSpeakers contextSpeakers,
    int maxContextSpeakers,
    int memoryShareMb,
    int clipSeconds,
    String privacyContact,
    @Nullable Long evidenceChoiceMadeAt,
    @Nullable VoiceEvidenceAcknowledgement evidenceAcknowledgement
) {
    public static final int PRIVACY_CONTACT_MAX_LENGTH = 256;

    public static final VoiceChatSettings DEFAULTS = new VoiceChatSettings(VoiceMutesMode.ENFORCE, false, true,
        VoiceNumberSetting.WINDOW_SECONDS.defaultValue(), VoiceContextSpeakers.TARGET_AND_CONVERSATION,
        VoiceNumberSetting.MAX_CONTEXT_SPEAKERS.defaultValue(), VoiceNumberSetting.MEMORY_SHARE_MB.defaultValue(),
        VoiceNumberSetting.CLIP_SECONDS.defaultValue(), "", null, null);

    public VoiceChatSettings {
        voiceMutes = voiceMutes != null ? voiceMutes : DEFAULTS.voiceMutes();
        contextSpeakers = contextSpeakers != null ? contextSpeakers : DEFAULTS.contextSpeakers();
        privacyContact = privacyContact != null ? privacyContact.strip() : "";
    }

    public VoiceChatSettings normalized() {
        int window = VoiceNumberSetting.WINDOW_SECONDS.bounded(windowSeconds);
        int clip = Math.min(window, VoiceNumberSetting.CLIP_SECONDS.bounded(clipSeconds));
        String contact = privacyContact.length() > PRIVACY_CONTACT_MAX_LENGTH
            ? privacyContact.substring(0, PRIVACY_CONTACT_MAX_LENGTH)
            : privacyContact;
        return new VoiceChatSettings(voiceMutes, evidenceEnabled, bufferEveryone, window, contextSpeakers,
            VoiceNumberSetting.MAX_CONTEXT_SPEAKERS.bounded(maxContextSpeakers),
            VoiceNumberSetting.MEMORY_SHARE_MB.bounded(memoryShareMb), clip, contact, evidenceChoiceMadeAt,
            evidenceAcknowledgement);
    }

    public int contextSpeakerLimit(VoiceClipReason reason) {
        return switch (reason) {
            case REPORT -> maxContextSpeakers;
            case STAFF, LIVE_FLAG -> conversationContext() ? maxContextSpeakers : 0;
        };
    }

    public boolean conversationContext() {
        return contextSpeakers != VoiceContextSpeakers.TARGET_ONLY;
    }

    public boolean processingActive() {
        return evidenceEnabled;
    }

    public boolean evidenceAcknowledged() {
        return evidenceAcknowledgement != null && evidenceAcknowledgement.current();
    }
}
