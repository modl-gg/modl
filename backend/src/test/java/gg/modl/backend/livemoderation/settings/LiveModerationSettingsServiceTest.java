package gg.modl.backend.livemoderation.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.Readiness;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.network.FeatureSettingsChanged;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgement;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.transcription.TranscriptionFailures;
import gg.modl.backend.voice.settings.LiveVoiceActivityChanged;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class LiveModerationSettingsServiceTest {
    private static final String TARGET = "4";
    private static final String FINGERPRINT = "fingerprint";
    private static final AcknowledgementInput ACCEPTED = new AcknowledgementInput(AcknowledgementKind.LIVE_TRANSCRIPTION,
        AcknowledgementKind.LIVE_TRANSCRIPTION.textRevision());
    private static final LiveModerationSettingsChange EVERYONE = LiveModerationSettingsChange.builder()
        .voice(new LiveVoicePolicy(LiveVoiceScope.EVERYONE, LiveVoicePolicy.WatchedCriteria.DEFAULTS)).build();

    private final LiveModerationSettingsStore store = mock(LiveModerationSettingsStore.class);
    private final LiveCalibration calibration = mock(LiveCalibration.class);
    private final ReadinessCalculator readiness = mock(ReadinessCalculator.class);
    private final LiveScreening screening = mock(LiveScreening.class);
    private final LiveModelConnection liveModel = mock(LiveModelConnection.class);
    private final LiveVoiceReadiness liveVoice = mock(LiveVoiceReadiness.class);
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
    private final Server server = TestServers.server("server", "owner@example.com");
    private LiveModerationSettings stored = LiveModerationSettings.DEFAULTS;
    private LiveModerationSettingsService service;

    @BeforeEach
    void setUp() {
        service = new LiveModerationSettingsService(store, new LiveRuleCompiler(), calibration, readiness, screening, liveModel, liveVoice,
            auditor, events, jobs, new MutableClock(Instant.parse("2026-12-01T12:00:00Z")));
        when(calibration.fingerprint(any())).thenReturn(FINGERPRINT);
        when(liveModel.ready()).thenReturn(Optional.empty());
        when(liveVoice.acknowledgements()).thenReturn(ProcessingAcknowledgements.NONE);
        when(store.current()).thenAnswer(invocation -> stored);
        when(store.versioned()).thenAnswer(invocation -> new VersionedSettings<>(stored, 1, null));
        when(store.updateExpecting(anyLong(), any(), any())).thenAnswer(invocation -> {
            UnaryOperator<LiveModerationSettings> change = invocation.getArgument(1);
            Consumer<SettingsWrite<LiveModerationSettings>> sameUnit = invocation.getArgument(2);
            LiveModerationSettings before = stored;
            stored = change.apply(before);
            VersionedSettings<LiveModerationSettings> after = new VersionedSettings<>(stored, 2, null);
            sameUnit.accept(new SettingsWrite<>(before, after));
            return after;
        });
    }

    @Test
    void anOutcomeCannotActBeforeItsAgreementIsProven() {
        when(readiness.of(TARGET, FINGERPRINT)).thenReturn(Readiness.of(TARGET, 49, 49));

        assertThatThrownBy(() -> service.update(server, "owner@example.com", SettingsFieldGroup.POLICY, 1, acting(), List.of()))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo(LiveModerationFailures.LIVE_OUTCOME_NOT_READY));
        verify(store, never()).updateExpecting(anyLong(), any(), any());
    }

    @Test
    void aReadyOutcomeMayActAndTheChangeIsAuditedAndPushedToServers() {
        when(readiness.of(TARGET, FINGERPRINT)).thenReturn(Readiness.of(TARGET, 60, 60));

        VersionedSettings<LiveModerationSettings> saved = service.update(server, "owner@example.com", SettingsFieldGroup.POLICY, 1,
            acting(), List.of());

        assertThat(saved.data().outcomes().acts(TARGET)).isTrue();
        verify(auditor).recordStaffAction(eq(server), eq("owner@example.com"), anyString());
        verify(events).publishEvent(any(FeatureSettingsChanged.class));
    }

    @Test
    void anActingOutcomeNeedsAMuteLength() {
        LiveOutcomePolicy outcomes = new LiveOutcomePolicy(List.of(new LiveOutcomePolicy.OutcomeRule(TARGET, LiveOutcomeMode.ACT, null)),
            LiveOutcomePolicy.DEFAULTS.alerts(), LiveOutcomePolicy.DEFAULTS.automodTicketsPerDay(),
            LiveOutcomePolicy.DEFAULTS.ticketWithoutEscalation(), false);

        assertThatThrownBy(() -> service.update(server, null, SettingsFieldGroup.POLICY, 1, policy(outcomes), List.of()))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo(LiveModerationFailures.LIVE_LIMITS_INVALID));
    }

    @Test
    void theDataFlowFieldsCannotBeChangedThroughThePolicyGroup() {
        LiveModerationSettingsChange mode = new LiveModerationSettingsChange(LiveChatMode.MEASURE, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(server, null, SettingsFieldGroup.POLICY, 1, mode, List.of()))
            .isInstanceOf(BaseApplicationException.class);
        assertThat(service.update(server, null, SettingsFieldGroup.DATA_FLOW, 1, mode, List.of()).data().chatMode())
            .isEqualTo(LiveChatMode.MEASURE);
    }

    @Test
    void theDataFlowGroupTakesPolicyFieldsInTheSameWrite() {
        LiveRaidPolicy raid = new LiveRaidPolicy(50, 10, 60, 12, 6, 30);

        VersionedSettings<LiveModerationSettings> saved = service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1,
            LiveModerationSettingsChange.builder().chatMode(LiveChatMode.MEASURE).raid(raid).build(), List.of());

        assertThat(saved.data().chatMode()).isEqualTo(LiveChatMode.MEASURE);
        assertThat(saved.data().raid()).isEqualTo(raid);
        verify(store).updateExpecting(anyLong(), any(), any());
    }

    @Test
    void theScreeningNoticeIsSentOnlyWhileChatIsReadAndLeavesTheServer() {
        when(screening.sendsToPublicProvider()).thenReturn(true);

        assertThat(service.screeningNotice(LiveModerationSettings.DEFAULTS)).isFalse();
        service.update(server, null, SettingsFieldGroup.DATA_FLOW, 1,
            new LiveModerationSettingsChange(LiveChatMode.OBSERVE, null, null, null, null, null, null, null), List.of());
        assertThat(service.screeningNotice(stored)).isTrue();

        when(screening.sendsToPublicProvider()).thenReturn(false);
        assertThat(service.screeningNotice(stored)).isFalse();
    }

    @Test
    void liveVoiceNeedsATranscriptionProviderAndItsAcknowledgement() {
        assertRefused(voiceMode(LiveVoiceMode.MEASURE), List.of(ACCEPTED), TranscriptionFailures.TRANSCRIPTION_NOT_CONFIGURED);
        when(liveVoice.transcriptionReady()).thenReturn(true);
        assertRefused(voiceMode(LiveVoiceMode.MEASURE), List.of(), SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OFF);

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, voiceMode(LiveVoiceMode.MEASURE), List.of(ACCEPTED));

        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.MEASURE);
        verify(liveVoice).acknowledge("owner@example.com", List.of(ACCEPTED));
        verify(events).publishEvent(any(LiveVoiceActivityChanged.class));
    }

    @Test
    void anAcknowledgementAlreadyGivenIsNotAskedForAgain() {
        when(liveVoice.transcriptionReady()).thenReturn(true);
        acknowledged();

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, voiceMode(LiveVoiceMode.OBSERVE), List.of());

        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OBSERVE);
    }

    @Test
    void turningLiveVoiceOffNeedsNoProvider() {
        stored = voiceMode(LiveVoiceMode.OBSERVE).appliedTo(stored, 1L);

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, voiceMode(LiveVoiceMode.OFF), List.of());

        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OFF);
        verify(events).publishEvent(any(LiveVoiceActivityChanged.class));
    }

    @Test
    void everyoneMayBeHeardOnlyByALocalTranscriptionProvider() {
        acknowledged();
        stored = voiceMode(LiveVoiceMode.OBSERVE).appliedTo(stored, 1L);
        assertRefused(EVERYONE, List.of(), LiveModerationFailures.LIVE_VOICE_NOT_LOCAL);
        assertThat(stored.voice().scope()).isEqualTo(LiveVoiceScope.WATCHED);

        when(liveVoice.everyoneAllowed()).thenReturn(true);
        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, EVERYONE, List.of());

        assertThat(stored.voice().scope()).isEqualTo(LiveVoiceScope.EVERYONE);
    }

    @Test
    void turningVoiceOnForEveryoneNeedsALocalTranscriptionProvider() {
        when(liveVoice.transcriptionReady()).thenReturn(true);
        stored = EVERYONE.appliedTo(stored, 1L);

        assertRefused(voiceMode(LiveVoiceMode.OBSERVE), List.of(ACCEPTED), LiveModerationFailures.LIVE_VOICE_NOT_LOCAL);
        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OFF);
    }

    @Test
    void aStoredEveryoneWithoutALocalProviderBlocksNeitherTurningVoiceOffNorAChatModeChange() {
        acknowledged();
        stored = dataFlow(LiveChatMode.OFF, LiveVoiceMode.OBSERVE).appliedTo(stored, 1L);

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, dataFlow(LiveChatMode.MEASURE, LiveVoiceMode.OBSERVE),
            List.of());
        assertThat(stored.chatMode()).isEqualTo(LiveChatMode.MEASURE);

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, dataFlow(LiveChatMode.MEASURE, LiveVoiceMode.OFF),
            List.of());
        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OFF);
    }

    @Test
    void anOwnerWhoAlreadyHearsVoiceIsAskedForANewTextOnTheNextDataFlowSaveOnly() {
        stored = voiceMode(LiveVoiceMode.OBSERVE).appliedTo(stored, 1L);
        LiveModerationSettingsChange chat = LiveModerationSettingsChange.builder().chatMode(LiveChatMode.MEASURE).build();
        LiveRaidPolicy raid = new LiveRaidPolicy(50, 10, 60, 12, 6, 30);

        assertRefused(chat, List.of(), SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
        assertThat(stored.voiceMode()).isEqualTo(LiveVoiceMode.OBSERVE);

        service.update(server, "staff@example.com", SettingsFieldGroup.POLICY, 1,
            LiveModerationSettingsChange.builder().raid(raid).build(), List.of());
        assertThat(stored.raid()).isEqualTo(raid);
        verify(liveVoice, never()).acknowledge(any(), any());

        service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, chat, List.of(ACCEPTED));
        assertThat(stored.chatMode()).isEqualTo(LiveChatMode.MEASURE);
        verify(liveVoice).acknowledge("owner@example.com", List.of(ACCEPTED));
    }

    @Test
    void theSettingsAreLoadedThroughTheScheduledJobsAfterTheCommit() {
        ArgumentCaptor<Runnable> job = ArgumentCaptor.forClass(Runnable.class);

        service.loadOnCommit();

        verify(jobs).run(anyString(), job.capture());
        verify(store, never()).versioned();
        job.getValue().run();
        verify(store).versioned();
    }

    @Test
    void savedThresholdsAreMergedIntoTheStoredOnes() {
        saveScreen(Map.of("harassment", 0.7, "hate", 0.6), 10);

        saveScreen(Map.of(), 20);
        assertThat(stored.screen().thresholds()).containsOnly(entry("harassment", 0.7), entry("hate", 0.6));
        assertThat(stored.screen().windowSeconds()).isEqualTo(20);

        saveScreen(Map.of("hate", 0.9, "violence", 0.5), 20);
        assertThat(stored.screen().thresholds()).containsOnly(entry("harassment", 0.7), entry("hate", 0.9), entry("violence", 0.5));
    }

    @Test
    void theScreeningNoticeFollowsWhereTheLiveModelRunsAndOnlyWhileFlagsReachIt() {
        LiveEscalationPolicy escalates = new LiveEscalationPolicy(true, LiveUsageLimits.DEFAULTS,
            LiveEscalationPolicy.DEFAULTS.contextLines(), LiveEscalationPolicy.DEFAULTS.contextSeconds());
        LiveModerationSettings observing = LiveModerationSettingsChange.builder().chatMode(LiveChatMode.OBSERVE).escalation(escalates).build()
            .appliedTo(stored, 1L);
        LiveModerationSettings measuring = LiveModerationSettingsChange.builder().chatMode(LiveChatMode.MEASURE).build()
            .appliedTo(observing, 1L);

        assertThat(service.screeningNotice(observing)).isFalse();

        when(liveModel.sendsToPublicProvider()).thenReturn(true);
        assertThat(service.screeningNotice(observing)).isTrue();
        assertThat(service.screeningNotice(measuring)).isFalse();
    }

    @Test
    void aChangedAiConnectionSendsTheSettingsToTheServersAgain() {
        service.chatDestinationChanged();

        verify(events).publishEvent(any(FeatureSettingsChanged.class));
    }

    private void saveScreen(Map<String, Double> thresholds, int windowSeconds) {
        service.update(server, "owner@example.com", SettingsFieldGroup.POLICY, 1,
            LiveModerationSettingsChange.builder().screen(new LiveScreenPolicy(thresholds, windowSeconds)).build(), List.of());
    }

    private void acknowledged() {
        when(liveVoice.acknowledgements()).thenReturn(new ProcessingAcknowledgements(List.of(
            new ProcessingAcknowledgement(AcknowledgementKind.LIVE_TRANSCRIPTION,
                AcknowledgementKind.LIVE_TRANSCRIPTION.textRevision(), "Owner", 1L, null))));
    }

    private void assertRefused(LiveModerationSettingsChange change, List<AcknowledgementInput> acknowledgements, String code) {
        assertThatThrownBy(() -> service.update(server, "owner@example.com", SettingsFieldGroup.DATA_FLOW, 1, change, acknowledgements))
            .isInstanceOfSatisfying(BaseApplicationException.class, failure -> assertThat(failure.getMachineCode()).isEqualTo(code));
    }

    private static LiveModerationSettingsChange dataFlow(LiveChatMode chat, LiveVoiceMode voice) {
        return LiveModerationSettingsChange.builder().chatMode(chat).voiceMode(voice).voice(EVERYONE.voice()).build();
    }

    private static LiveModerationSettingsChange voiceMode(LiveVoiceMode mode) {
        return LiveModerationSettingsChange.builder().voiceMode(mode).build();
    }

    private static LiveModerationSettingsChange acting() {
        LiveOutcomePolicy outcomes = new LiveOutcomePolicy(List.of(new LiveOutcomePolicy.OutcomeRule(TARGET, LiveOutcomeMode.ACT, 10)),
            LiveOutcomePolicy.DEFAULTS.alerts(), LiveOutcomePolicy.DEFAULTS.automodTicketsPerDay(),
            LiveOutcomePolicy.DEFAULTS.ticketWithoutEscalation(), false);
        return policy(outcomes);
    }

    private static LiveModerationSettingsChange policy(LiveOutcomePolicy outcomes) {
        return new LiveModerationSettingsChange(null, null, null, null, null, outcomes, null, null);
    }
}
