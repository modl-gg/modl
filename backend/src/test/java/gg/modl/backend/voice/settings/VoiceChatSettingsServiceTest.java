package gg.modl.backend.voice.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.network.FeatureSettingsChanged;
import gg.modl.backend.punishment.enforcement.MuteRuleChangePublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsDocumentService.RawSettingsState;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import java.time.Instant;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class VoiceChatSettingsServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final String ACTOR = "owner@example.com";

    private final Server server = TestServers.server("server", ACTOR);
    private final VoiceChatSettingsStore store = mock(VoiceChatSettingsStore.class);
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final AuditActors auditActors = mock(AuditActors.class);
    private final MuteRuleChangePublisher muteRuleChanges = mock(MuteRuleChangePublisher.class);
    private final LiveVoiceActivity liveVoice = mock(LiveVoiceActivity.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
    private final VoiceChatSettingsService service = new VoiceChatSettingsService(store, auditor, auditActors,
        muteRuleChanges, liveVoice, events, new MutableClock(NOW), jobs);
    private VoiceChatSettings stored = VoiceChatSettings.DEFAULTS;

    @BeforeEach
    void storeAppliesChanges() {
        when(auditActors.account(server, ACTOR)).thenReturn(new AuditActor("Owner"));
        when(store.versioned()).thenAnswer(call -> new VersionedSettings<>(stored, 0, null));
        when(store.updateExpecting(eq(0L), any(), any())).thenAnswer(call -> {
            UnaryOperator<VoiceChatSettings> change = call.getArgument(1);
            Consumer<SettingsWrite<VoiceChatSettings>> inTheSameUnit = call.getArgument(2);
            VersionedSettings<VoiceChatSettings> after = new VersionedSettings<>(change.apply(stored).normalized(), 1, NOW);
            inTheSameUnit.accept(new SettingsWrite<>(stored, after));
            stored = after.data();
            return after;
        });
    }

    @Test
    void turningVoiceMutesOffIsAuditedAndResyncsThePlayers() {
        VersionedSettings<VoiceChatSettings> saved = service.update(server, ACTOR, SettingsFieldGroup.POLICY, 0,
            VoiceChatSettingsChange.builder().voiceMutes(VoiceMutesMode.OFF).build());

        assertThat(saved.data().voiceMutes()).isEqualTo(VoiceMutesMode.OFF);
        assertThat(service.voiceMutesEnforced()).isFalse();
        verify(auditor).recordStaffAction(server, ACTOR, "Changed voice chat settings: voice mutes");
        verify(muteRuleChanges).afterCommit(server);
        ArgumentCaptor<FeatureSettingsChanged> published = ArgumentCaptor.forClass(FeatureSettingsChanged.class);
        verify(events).publishEvent(published.capture());
        FeatureSettingsEvent event = published.getValue().settings();
        assertThat(event.hasReplays()).isFalse();
        assertThat(event.getVoice().getVersion()).isEqualTo(1);
    }

    @Test
    void liveVoiceModerationKeepsVoiceProcessingActiveWithoutEvidence() {
        FeatureSettingsEvent.Builder off = FeatureSettingsEvent.newBuilder();
        service.contribute(off);
        assertThat(off.getVoice().getProcessingActive()).isFalse();
        when(liveVoice.active()).thenReturn(true);

        service.liveVoiceActivityChanged();

        ArgumentCaptor<FeatureSettingsChanged> published = ArgumentCaptor.forClass(FeatureSettingsChanged.class);
        verify(events).publishEvent(published.capture());
        assertThat(published.getValue().settings().getVoice().getProcessingActive()).isTrue();
        assertThat(published.getValue().settings().getVoice().getEvidenceEnabled()).isFalse();
    }

    @Test
    void theSettingsAreLoadedOnceTheStartHasCommittedOnTheDatabaseLane() {
        service.loadOnCommit();

        verify(store, never()).versioned();
        ArgumentCaptor<Runnable> load = ArgumentCaptor.forClass(Runnable.class);
        verify(jobs).run(anyString(), load.capture());
        load.getValue().run();
        verify(store).versioned();
    }

    @Test
    void aSettingAnOlderDocumentDoesNotNameReadsAsItsDefault() {
        SettingsDocumentService documents = mock(SettingsDocumentService.class);
        when(documents.getRawState(SettingsType.VOICE_CHAT.id()))
            .thenReturn(new RawSettingsState(Map.of("evidenceEnabled", true), 1, NOW, true));

        VoiceChatSettings read = new VoiceChatSettingsStore(documents, new ImmediateUnitOfWork()).versioned().data();

        assertThat(read.evidenceEnabled()).isTrue();
        assertThat(read.bufferEveryone()).isTrue();
    }

    @Test
    void aPrivacyContactIsMeasuredInCharactersAndNeverCutInsideOne() {
        String longest = "\uD83D\uDE00".repeat(VoiceChatSettings.PRIVACY_CONTACT_MAX_LENGTH);

        VersionedSettings<VoiceChatSettings> saved = service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().privacyContact(longest).build());
        assertThat(saved.data().privacyContact()).isEqualTo(longest);

        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().privacyContact("a" + longest).build())).isInstanceOf(ValidationException.class);
        VoiceChatSettings tooLong = VoiceChatSettingsChange.builder().privacyContact("a" + longest).build()
            .appliedTo(VoiceChatSettings.DEFAULTS, null, 0);
        assertThat(tooLong.normalized().privacyContact()).isEqualTo("a" + longest.substring(2));
    }

    @Test
    void aChangeThatKeepsVoiceMutesDoesNotResync() {
        service.update(server, ACTOR, SettingsFieldGroup.POLICY, 0, VoiceChatSettingsChange.builder().clipSeconds(30).build());

        verify(muteRuleChanges, never()).afterCommit(any());
    }

    @Test
    void dataFlowFieldsAreRefusedOnThePolicyRoute() {
        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.POLICY, 0,
            VoiceChatSettingsChange.builder().bufferEveryone(false).build()))
            .isInstanceOf(ValidationException.class)
            .hasFieldOrPropertyWithValue("machineCode", SettingsFailures.SETTINGS_FIELD_OUTSIDE_GROUP);
        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.POLICY, 0,
            VoiceChatSettingsChange.builder().evidenceAcknowledgementRevision(1).build()))
            .hasFieldOrPropertyWithValue("machineCode", SettingsFailures.SETTINGS_FIELD_OUTSIDE_GROUP);
        verify(store, never()).updateExpecting(anyLong(), any(), any());
    }

    @Test
    void theWindowAndTheClipLengthGrowAndShrinkTogetherOnTheDataFlowRoute() {
        VersionedSettings<VoiceChatSettings> grown = service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().windowSeconds(300).clipSeconds(300).build());
        assertThat(grown.data().windowSeconds()).isEqualTo(300);
        assertThat(grown.data().clipSeconds()).isEqualTo(300);

        VersionedSettings<VoiceChatSettings> shrunk = service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().windowSeconds(30).clipSeconds(30).build());
        assertThat(shrunk.data().windowSeconds()).isEqualTo(30);
        assertThat(shrunk.data().clipSeconds()).isEqualTo(30);
    }

    @Test
    void evidenceNeedsTheCurrentAcknowledgement() {
        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().evidenceEnabled(true).build()))
            .hasFieldOrPropertyWithValue("machineCode", SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().evidenceEnabled(true)
                .evidenceAcknowledgementRevision(VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION + 1).build()))
            .hasFieldOrPropertyWithValue("machineCode", SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);

        VersionedSettings<VoiceChatSettings> saved = service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().evidenceEnabled(true)
                .evidenceAcknowledgementRevision(VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION).build());

        assertThat(saved.data().evidenceEnabled()).isTrue();
        assertThat(saved.data().evidenceChoiceMadeAt()).isEqualTo(NOW.toEpochMilli());
        assertThat(saved.data().evidenceAcknowledgement())
            .isEqualTo(new VoiceEvidenceAcknowledgement(VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION, "Owner",
                NOW.toEpochMilli()));
        verify(auditor).recordStaffAction(server, ACTOR,
            "Changed voice chat settings: voice evidence, voice evidence acknowledgement");
    }

    @Test
    void anOutdatedAcknowledgementStopsOnlyDataFlowChanges() {
        stored = VoiceChatSettingsChange.builder().evidenceEnabled(true).build().appliedTo(VoiceChatSettings.DEFAULTS,
            new VoiceEvidenceAcknowledgement(VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION - 1, "Owner", 0), 0);

        assertThatThrownBy(() -> service.update(server, ACTOR, SettingsFieldGroup.DATA_FLOW, 0,
            VoiceChatSettingsChange.builder().bufferEveryone(false).build()))
            .hasFieldOrPropertyWithValue("machineCode", SettingsFailures.ACKNOWLEDGEMENT_REQUIRED);
        VersionedSettings<VoiceChatSettings> saved = service.update(server, ACTOR, SettingsFieldGroup.POLICY, 0,
            VoiceChatSettingsChange.builder().clipSeconds(30).build());

        assertThat(saved.data().clipSeconds()).isEqualTo(30);
        assertThat(saved.data().evidenceAcknowledged()).isFalse();
    }

    @Test
    void boundsAndTheClipLengthAreChecked() {
        assertRefused(VoiceChatSettingsChange.builder().clipSeconds(5).build(), SettingsFieldGroup.POLICY);
        assertRefused(VoiceChatSettingsChange.builder().memoryShareMb(4096).build(), SettingsFieldGroup.POLICY);
        assertRefused(VoiceChatSettingsChange.builder().windowSeconds(10).build(), SettingsFieldGroup.DATA_FLOW);
        assertRefused(VoiceChatSettingsChange.builder().privacyContact("x".repeat(257)).build(), SettingsFieldGroup.DATA_FLOW);
        assertRefused(VoiceChatSettingsChange.builder().windowSeconds(30).build(), SettingsFieldGroup.DATA_FLOW);
        verify(auditor, never()).recordStaffAction(any(), anyString(), anyString());
    }

    private void assertRefused(VoiceChatSettingsChange change, SettingsFieldGroup group) {
        assertThatThrownBy(() -> service.update(server, ACTOR, group, 0, change)).isInstanceOf(ValidationException.class);
    }
}
