package gg.modl.backend.instance;

import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningProvider;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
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
    private final LiveScreening screening;
    private final LiveEscalator escalator;

    public Facts of(Server server) {
        VoiceChatSettings voice = voiceChat.view().data();
        DataRetentionSettings retention = dataRetention.getDataRetentionSettings(server);
        LiveModerationSettings live = liveModeration.current();
        LiveVoiceMode liveVoice = live.voiceMode();
        String transcriptionProvider = voice.evidenceEnabled() || liveVoice.processes()
            ? transcription.usable().map(connection -> connection.provider().displayName()).orElse(null)
            : null;
        String screeningProvider = live.chatMode().ingests() || liveVoice.processes()
            ? ScreeningCatalog.of(screening.activeKind()).map(ScreeningProvider::displayName).orElse(null)
            : null;
        return new Facts(voice.evidenceEnabled(), live.chatMode(), liveVoice, voice.windowSeconds(), voice.clipSeconds(),
            retention.getVoiceClipDays(), retention.getVoiceLogDays(), retention.getChatLogDays(), voice.contextSpeakerLimit(VoiceClipReason.REPORT),
            voice.contextSpeakerLimit(VoiceClipReason.STAFF) > 0 ? VoiceContextSpeakers.TARGET_AND_CONVERSATION : VoiceContextSpeakers.TARGET_ONLY,
            voice.privacyContact(), transcriptionProvider, screeningProvider, aiProcessing(server, live, voice.evidenceEnabled()));
    }

    private AiProcessing aiProcessing(Server server, LiveModerationSettings live, boolean voiceEvidence) {
        AiConnectionState state = aiConnections.state();
        if (state.ready().isEmpty() || state.provider() == null) {
            return AiProcessing.NONE;
        }
        AIModerationSettings review = aiModeration.getAIModerationSettings(server);
        boolean escalates = live.escalation().enabled() && escalator.available();
        return new AiProcessing(state.provider().displayName(), review.isEnableAIReview(),
            review.isEnableAIReview() && review.isAnalyzeVoiceReports() && voiceEvidence,
            escalates && live.opensEpisodes(EpisodeSource.CHAT), escalates && live.opensEpisodes(EpisodeSource.VOICE));
    }

    public record Facts(
        boolean voiceEvidence,
        LiveChatMode liveChatMode,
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
        @Nullable String screeningProvider,
        AiProcessing ai
    ) {
    }

    public record AiProcessing(@Nullable String provider, boolean chatReports, boolean voiceReports, boolean liveChat, boolean liveVoice) {
        static final AiProcessing NONE = new AiProcessing(null, false, false, false, false);

        public boolean active() {
            return chatReports || voiceReports || liveChat || liveVoice;
        }
    }
}
