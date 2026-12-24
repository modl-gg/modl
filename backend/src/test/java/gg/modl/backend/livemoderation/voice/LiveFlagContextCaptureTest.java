package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.network.BackendVoiceCapture;
import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import gg.modl.backend.voice.settings.VoiceContextSpeakers;
import org.junit.jupiter.api.Test;

class LiveFlagContextCaptureTest {
    private final VoiceChatSettingsStore voiceChat = mock(VoiceChatSettingsStore.class);
    private final NetworkHub network = mock(NetworkHub.class);
    private final LiveFlagContextCapture capture = new LiveFlagContextCapture(voiceChat, network, new MutableClock(LiveVoiceFixtures.NOW));

    @Test
    void theConversationAroundAFlagIsCapturedForItsTicket() {
        use(true, VoiceChatSettings.DEFAULTS.contextSpeakers());

        capture.request(SPEAKER, "PLAYER-1");

        verify(network).requestBackendVoiceCapture(new BackendVoiceCapture(SPEAKER, "PLAYER-1", LiveVoiceFixtures.NOW, true));
    }

    @Test
    void nothingIsCapturedWhileVoiceEvidenceOrContextIsOff() {
        use(false, VoiceChatSettings.DEFAULTS.contextSpeakers());
        capture.request(SPEAKER, "PLAYER-1");
        use(true, VoiceContextSpeakers.TARGET_ONLY);
        capture.request(SPEAKER, "PLAYER-1");

        verify(network, never()).requestBackendVoiceCapture(any());
    }

    private void use(boolean evidence, VoiceContextSpeakers contextSpeakers) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        VoiceChatSettings settings = new VoiceChatSettings(defaults.voiceMutes(), evidence, defaults.bufferEveryone(),
            defaults.windowSeconds(), contextSpeakers, defaults.maxContextSpeakers(), defaults.memoryShareMb(), defaults.clipSeconds(), "",
            null, null);
        when(voiceChat.versioned()).thenReturn(new VersionedSettings<>(settings, 1L, LiveVoiceFixtures.NOW));
    }
}
