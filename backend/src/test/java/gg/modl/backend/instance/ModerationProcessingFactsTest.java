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
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;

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
    private ModerationProcessingFacts facts;

    @BeforeEach
    void setUp() {
        DataRetentionSettingsService retention = mock(DataRetentionSettingsService.class);
        when(retention.getDataRetentionSettings(any())).thenReturn(DataRetentionSettings.builder().build());
        when(transcription.usable()).thenReturn(Optional.of(TRANSCRIPTION));
        when(liveModeration.current()).thenReturn(LiveModerationSettings.DEFAULTS);
        facts = new ModerationProcessingFacts(voiceChat, retention, transcription, aiConnections, aiModeration, liveModeration);
    }

    @Test
    void theProvidersAreNamedOnlyWhileTheyProcessData() {
        voiceEvidence(true);
        aiReview(true, AiConnectionState.Readiness.READY);

        ModerationProcessingFacts.Facts active = facts.of(server);

        assertThat(active.voiceEvidence()).isTrue();
        assertThat(active.transcriptionProvider()).isEqualTo("Deepgram");
        assertThat(active.analysisProvider()).isEqualTo(AI.provider().displayName());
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
        LiveModerationSettings defaults = LiveModerationSettings.DEFAULTS;
        when(liveModeration.current()).thenReturn(new LiveModerationSettings(defaults.chatMode(), LiveVoiceMode.OBSERVE, 1L,
            defaults.rules(), defaults.screen(), defaults.escalation(), defaults.outcomes(), defaults.raid(), defaults.voice()));

        ModerationProcessingFacts.Facts current = facts.of(server);

        assertThat(current.voiceEvidence()).isFalse();
        assertThat(current.liveVoiceMode()).isEqualTo(LiveVoiceMode.OBSERVE);
        assertThat(current.transcriptionProvider()).isEqualTo("Deepgram");
    }

    @Test
    void chatAnalysisIsNotNamedWhenReviewIsOffOrTheConnectionIsNotReady() {
        voiceEvidence(true);

        aiReview(false, AiConnectionState.Readiness.READY);
        assertThat(facts.of(server).analysisProvider()).isNull();

        aiReview(true, AiConnectionState.Readiness.KEY_MISSING);
        assertThat(facts.of(server).analysisProvider()).isNull();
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
