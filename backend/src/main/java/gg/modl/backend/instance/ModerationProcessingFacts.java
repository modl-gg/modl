package gg.modl.backend.instance;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsService;
import gg.modl.backend.voice.settings.VoiceContextSpeakers;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ModerationProcessingFacts {
    private final VoiceChatSettingsService voiceChat;
    private final DataRetentionSettingsService dataRetention;
    private final TranscriptionSettingsService transcription;

    public Facts of(Server server) {
        VoiceChatSettings voice = voiceChat.view().data();
        DataRetentionSettings retention = dataRetention.getDataRetentionSettings(server);
        TranscriptionProviderDefinition provider = transcription.state().provider();
        String transcriptionProvider = provider == null ? null : provider.displayName();
        return new Facts(voice.processingActive(), voice.windowSeconds(), retention.getVoiceClipDays(),
            retention.getVoiceLogDays(), retention.getChatLogDays(), voice.contextSpeakers(), voice.privacyContact(),
            transcriptionProvider);
    }

    public record Facts(
        boolean voiceEvidence,
        int voiceWindowSeconds,
        int voiceClipDays,
        int voiceLogDays,
        int chatLogDays,
        VoiceContextSpeakers voiceContext,
        String privacyContact,
        @Nullable String transcriptionProvider
    ) {
    }
}
