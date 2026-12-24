package gg.modl.backend.instance;

import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.voice.data.VoiceClipReason;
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
    private final AiConnections aiConnections;
    private final AIModerationSettingsService aiModeration;
    private final LiveModerationSettingsStore liveModeration;

    public Facts of(Server server) {
        VoiceChatSettings voice = voiceChat.view().data();
        DataRetentionSettings retention = dataRetention.getDataRetentionSettings(server);
        LiveVoiceMode liveVoice = liveModeration.current().voiceMode();
        String transcriptionProvider = voice.evidenceEnabled() || liveVoice.processes()
            ? transcription.usable().map(connection -> connection.provider().displayName()).orElse(null)
            : null;
        return new Facts(voice.evidenceEnabled(), liveVoice, voice.windowSeconds(), voice.clipSeconds(), retention.getVoiceClipDays(),
            retention.getVoiceLogDays(), retention.getChatLogDays(), voice.contextSpeakerLimit(VoiceClipReason.REPORT),
            voice.contextSpeakerLimit(VoiceClipReason.STAFF) > 0 ? VoiceContextSpeakers.TARGET_AND_CONVERSATION : VoiceContextSpeakers.TARGET_ONLY,
            voice.privacyContact(), transcriptionProvider, analysisProvider(server));
    }

    private @Nullable String analysisProvider(Server server) {
        if (!aiModeration.getAIModerationSettings(server).isEnableAIReview()) {
            return null;
        }
        AiConnectionState state = aiConnections.state();
        return state.ready().isPresent() && state.provider() != null ? state.provider().displayName() : null;
    }

    public record Facts(
        boolean voiceEvidence,
        LiveVoiceMode liveVoiceMode,
        int voiceWindowSeconds,
        int voiceClipSeconds,
        int voiceClipDays,
        int voiceLogDays,
        int chatLogDays,
        int voiceReportContextSpeakers,
        VoiceContextSpeakers voiceCaptureContext,
        String privacyContact,
        @Nullable String transcriptionProvider,
        @Nullable String analysisProvider
    ) {
    }
}
