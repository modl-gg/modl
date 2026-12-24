package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.livemoderation.ingest.LiveContextCapture;
import gg.modl.backend.network.BackendVoiceCapture;
import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LiveFlagContextCapture implements LiveContextCapture {
    private final VoiceChatSettingsStore voiceChat;
    private final NetworkHub network;
    private final Clock clock;

    @Override
    public void request(String speakerUuid, String ticketId) {
        VoiceChatSettings settings = voiceChat.versioned().data();
        if (settings.evidenceEnabled() && settings.conversationContext()) {
            network.requestBackendVoiceCapture(BackendVoiceCapture.liveFlag(UuidUtils.normalize(speakerUuid), ticketId, clock.instant(), settings));
        }
    }
}
