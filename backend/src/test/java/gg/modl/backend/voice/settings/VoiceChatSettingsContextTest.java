package gg.modl.backend.voice.settings;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.voice.data.VoiceClipReason;
import org.junit.jupiter.api.Test;

class VoiceChatSettingsContextTest {
    @Test
    void aLiveFlagClipFollowsTheContextChoiceLikeAStaffClip() {
        assertThat(withContext(VoiceContextSpeakers.TARGET_AND_CONVERSATION).contextSpeakerLimit(VoiceClipReason.LIVE_FLAG))
            .isEqualTo(VoiceChatSettings.DEFAULTS.maxContextSpeakers());
        assertThat(withContext(VoiceContextSpeakers.TARGET_ONLY).contextSpeakerLimit(VoiceClipReason.LIVE_FLAG)).isZero();
    }

    @Test
    void aStaffClipFollowsTheContextChoice() {
        assertThat(withContext(VoiceContextSpeakers.TARGET_ONLY).contextSpeakerLimit(VoiceClipReason.STAFF)).isZero();
        assertThat(withContext(VoiceContextSpeakers.TARGET_AND_CONVERSATION).contextSpeakerLimit(VoiceClipReason.STAFF))
            .isEqualTo(VoiceChatSettings.DEFAULTS.maxContextSpeakers());
    }

    @Test
    void aReportClipKeepsWhatTheReporterHeard() {
        assertThat(withContext(VoiceContextSpeakers.TARGET_ONLY).contextSpeakerLimit(VoiceClipReason.REPORT))
            .isEqualTo(VoiceChatSettings.DEFAULTS.maxContextSpeakers());
    }

    private static VoiceChatSettings withContext(VoiceContextSpeakers context) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        return new VoiceChatSettings(defaults.voiceMutes(), true, defaults.bufferEveryone(), defaults.windowSeconds(), context,
            defaults.maxContextSpeakers(), defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null);
    }
}
