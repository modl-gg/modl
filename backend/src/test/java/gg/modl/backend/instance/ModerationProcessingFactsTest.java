package gg.modl.backend.instance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.instance.ModerationProcessingFacts.AiProcessing;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.settings.LiveChatMode;
import gg.modl.backend.livemoderation.settings.LiveEscalationPolicy;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.backend.voice.settings.VoiceChatSettingsService;
import gg.modl.backend.voice.settings.VoiceContextSpeakers;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModerationProcessingFactsTest {
    private static final AiConnection AI = new AiConnection(new AiProviderCatalog().find("openai").orElseThrow(),
        URI.create("https://api.openai.com/v1"), "key", "m", null);
    private static final TranscriptionConnection TRANSCRIPTION = new TranscriptionConnection(
        new TranscriptionProviderCatalog().find("deepgram").orElseThrow(), URI.create("https://api.deepgram.com/v1"), "key", "nova",
        List.of());

    private final Server server = TestServers.server("server", "owner@example.com");
    private final VoiceChatSettingsService voiceChat = mock(VoiceChatSettingsService.class);
    private final TranscriptionSettingsService transcription = mock(TranscriptionSettingsService.class);
    private final AiConnections aiConnections = mock(AiConnections.class);
    private final AIModerationSettingsService aiModeration = mock(AIModerationSettingsService.class);
    private final LiveModerationSettingsStore liveModeration = mock(LiveModerationSettingsStore.class);
    private final LiveScreening screening = mock(LiveScreening.class);
    private final LiveEscalator escalator = mock(LiveEscalator.class);
    private ModerationProcessingFacts facts;

    @BeforeEach
    void setUp() {
        DataRetentionSettingsService retention = mock(DataRetentionSettingsService.class);
        when(retention.getDataRetentionSettings(any())).thenReturn(DataRetentionSettings.builder().build());
        when(transcription.usable()).thenReturn(Optional.of(TRANSCRIPTION));
        when(liveModeration.current()).thenReturn(LiveModerationSettings.DEFAULTS);
        when(screening.activeKind()).thenReturn(ScreeningKind.NONE);
        facts = new ModerationProcessingFacts(voiceChat, retention, transcription, aiConnections, aiModeration, liveModeration,
            screening, escalator);
    }

    @Test
    void theProvidersAreNamedOnlyWhileTheyProcessData() {
        voiceEvidence(true);
        aiReview(true, AiConnectionState.Readiness.READY);

        ModerationProcessingFacts.Facts active = facts.of(server);

        assertThat(active.voiceEvidence()).isTrue();
        assertThat(active.transcriptionProvider()).isEqualTo("Deepgram");
        assertThat(active.screeningProvider()).isNull();
        assertThat(active.ai()).isEqualTo(new AiProcessing(AI.provider().displayName(), true, false, false, false));
    }

    @Test
    void transcriptionIsNotNamedWhileVoiceEvidenceIsOff() {
        voiceEvidence(false);
        aiReview(true, AiConnectionState.Readiness.READY);

        assertThat(facts.of(server).transcriptionProvider()).isNull();
    }

    @Test
    void liveVoiceNamesTheTranscriptionProviderWithoutVoiceEvidence() {
        voiceEvidence(false);
        aiReview(false, AiConnectionState.Readiness.READY);
        live(LiveChatMode.OFF, LiveVoiceMode.OBSERVE, false);

        ModerationProcessingFacts.Facts current = facts.of(server);

        assertThat(current.voiceEvidence()).isFalse();
        assertThat(current.liveVoiceMode()).isEqualTo(LiveVoiceMode.OBSERVE);
        assertThat(current.transcriptionProvider()).isEqualTo("Deepgram");
    }

    @Test
    void chatAnalysisIsNotNamedWhenReviewIsOffOrTheConnectionIsNotReady() {
        voiceEvidence(true);

        aiReview(false, AiConnectionState.Readiness.READY);
        assertThat(facts.of(server).ai().active()).isFalse();

        aiReview(true, AiConnectionState.Readiness.KEY_MISSING);
        assertThat(facts.of(server).ai().active()).isFalse();
    }

    @Test
    void screeningIsNamedOnlyWhileItIsUsedForChatOrVoice() {
        voiceEvidence(false);
        aiReview(false, AiConnectionState.Readiness.KEY_MISSING);
        when(screening.activeKind()).thenReturn(ScreeningKind.MODERATION_API);
        assertThat(facts.of(server).screeningProvider()).isNull();

        live(LiveChatMode.MEASURE, LiveVoiceMode.OFF, false);
        assertThat(facts.of(server).liveChatMode()).isEqualTo(LiveChatMode.MEASURE);
        assertThat(facts.of(server).screeningProvider()).isEqualTo("OpenAI moderation");

        live(LiveChatMode.OFF, LiveVoiceMode.MEASURE, false);
        assertThat(facts.of(server).screeningProvider()).isEqualTo("OpenAI moderation");

        when(screening.activeKind()).thenReturn(ScreeningKind.NONE);
        assertThat(facts.of(server).screeningProvider()).isNull();
    }

    @Test
    void escalationIsNamedPerSourceWithoutReportAnalysis() {
        voiceEvidence(false);
        aiReview(false, AiConnectionState.Readiness.READY);
        when(escalator.available()).thenReturn(true);
        String provider = AI.provider().displayName();

        live(LiveChatMode.OBSERVE, LiveVoiceMode.MEASURE, true);
        assertThat(facts.of(server).ai()).isEqualTo(new AiProcessing(provider, false, false, true, false));

        live(LiveChatMode.MEASURE, LiveVoiceMode.OBSERVE, true);
        assertThat(facts.of(server).ai()).isEqualTo(new AiProcessing(provider, false, false, false, true));

        when(escalator.available()).thenReturn(false);
        assertThat(facts.of(server).ai().active()).isFalse();
    }

    @Test
    void voiceReportAnalysisIsNamedWhileVoiceEvidenceIsSaved() {
        when(aiModeration.getAIModerationSettings(any()))
            .thenReturn(AIModerationSettings.builder().enableAIReview(true).analyzeVoiceReports(true).build());
        when(aiConnections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.READY, AI.provider(), Optional.of(AI),
            CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));

        voiceEvidence(true);
        assertThat(facts.of(server).ai().voiceReports()).isTrue();

        voiceEvidence(false);
        assertThat(facts.of(server).ai().voiceReports()).isFalse();
    }

    @Test
    void reportsAreDescribedByTheReporterViewWhateverStaffCapturesSave() {
        voiceEvidence(true, VoiceContextSpeakers.TARGET_ONLY, 5);
        aiReview(false, AiConnectionState.Readiness.READY);

        ModerationProcessingFacts.Facts current = facts.of(server);

        assertThat(current.voiceReportContextSpeakers()).isEqualTo(5);
        assertThat(current.voiceCaptureContext()).isEqualTo(VoiceContextSpeakers.TARGET_ONLY);

        voiceEvidence(true, VoiceContextSpeakers.TARGET_AND_CONVERSATION, 3);

        assertThat(facts.of(server).voiceReportContextSpeakers()).isEqualTo(3);
        assertThat(facts.of(server).voiceCaptureContext()).isEqualTo(VoiceContextSpeakers.TARGET_AND_CONVERSATION);
    }

    private void live(LiveChatMode chat, LiveVoiceMode voice, boolean escalation) {
        LiveModerationSettings defaults = LiveModerationSettings.DEFAULTS;
        LiveEscalationPolicy policy = defaults.escalation();
        when(liveModeration.current()).thenReturn(new LiveModerationSettings(chat, voice, 1L, defaults.rules(), defaults.screen(),
            new LiveEscalationPolicy(escalation, policy.limits(), policy.contextLines(), policy.contextSeconds()), defaults.outcomes(),
            defaults.raid(), defaults.voice()));
    }

    private void voiceEvidence(boolean enabled) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        voiceEvidence(enabled, defaults.contextSpeakers(), defaults.maxContextSpeakers());
    }

    private void voiceEvidence(boolean enabled, VoiceContextSpeakers context, int maxContextSpeakers) {
        VoiceChatSettings defaults = VoiceChatSettings.DEFAULTS;
        VoiceChatSettings settings = new VoiceChatSettings(defaults.voiceMutes(), enabled, defaults.bufferEveryone(),
            defaults.windowSeconds(), context, maxContextSpeakers, defaults.memoryShareMb(), defaults.clipSeconds(), "", null, null);
        when(voiceChat.view()).thenReturn(new VersionedSettings<>(settings, 1L, null));
    }

    private void aiReview(boolean enabled, AiConnectionState.Readiness readiness) {
        when(aiModeration.getAIModerationSettings(any())).thenReturn(AIModerationSettings.builder().enableAIReview(enabled).build());
        when(aiConnections.state()).thenReturn(new AiConnectionState(readiness, AI.provider(), Optional.of(AI),
            CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));
    }
}
