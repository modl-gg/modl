package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.database.DatabaseUnavailableException;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.LiveScreeningChanged;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.network.FeatureSettingsChanged;
import gg.modl.backend.network.FeatureSettingsContributor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.time.Clock;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import gg.modl.backend.settings.acknowledgement.AcknowledgementInput;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.voice.settings.LiveVoiceActivityChanged;
import java.util.List;

@Service
@Slf4j
public class LiveModerationSettingsService implements FeatureSettingsContributor {
    public static final int SEGMENT_MIN_SECONDS = 10;
    public static final int SEGMENT_MAX_SECONDS = 30;

    private final LiveModerationSettingsStore store;
    private final LiveRuleCompiler compiler;
    private final LiveCalibration calibration;
    private final ReadinessCalculator readiness;
    private final LiveScreening screening;
    private final LiveModelConnection liveModel;
    private final LiveVoiceReadiness liveVoice;
    private final PanelActionAuditor auditor;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public LiveModerationSettingsService(LiveModerationSettingsStore store, LiveRuleCompiler compiler, LiveCalibration calibration,
                                         ReadinessCalculator readiness, LiveScreening screening, LiveModelConnection liveModel,
                                         LiveVoiceReadiness liveVoice, PanelActionAuditor auditor, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.compiler = compiler;
        this.calibration = calibration;
        this.readiness = readiness;
        this.screening = screening;
        this.liveModel = liveModel;
        this.liveVoice = liveVoice;
        this.auditor = auditor;
        this.events = events;
        this.clock = clock;
    }

    public VersionedSettings<LiveModerationSettings> view() {
        return store.versioned();
    }

    public String rulesRevision(LiveModerationSettings settings) {
        return compiler.compiled(settings.rules()).revision();
    }

    public String fingerprint(LiveModerationSettings settings) {
        return calibration.fingerprint(settings);
    }

    public ScreeningKind screeningKind() {
        return screening.configuredKind();
    }

    public boolean escalationReady() {
        return liveModel.ready().isPresent();
    }

    public boolean voiceTranscriptionReady() {
        return liveVoice.transcriptionReady();
    }

    public boolean voiceEveryoneAllowed() {
        return liveVoice.everyoneAllowed();
    }

    public ProcessingAcknowledgements acknowledgements() {
        return liveVoice.acknowledgements();
    }

    public VersionedSettings<LiveModerationSettings> update(Server server, @Nullable String actorEmail, SettingsFieldGroup group,
                                                            long expectedVersion, LiveModerationSettingsChange change) {
        return update(server, actorEmail, group, expectedVersion, change, List.of());
    }

    public VersionedSettings<LiveModerationSettings> update(Server server, @Nullable String actorEmail, SettingsFieldGroup group,
                                                            long expectedVersion, LiveModerationSettingsChange change,
                                                            List<AcknowledgementInput> acknowledgements) {
        requireInGroup(group, change);
        if (!acknowledgements.isEmpty() && (group != SettingsFieldGroup.DATA_FLOW || actorEmail == null)) {
            throw SettingsFailures.fieldOutsideGroup("acknowledgements");
        }
        requireValid(change);
        long now = clock.millis();
        LiveModerationSettings predicted = change.appliedTo(store.current(), now);
        Set<String> checked = requireReady(store.current(), predicted);
        VersionedSettings<LiveModerationSettings> saved = store.updateExpecting(expectedVersion,
            current -> {
                LiveModerationSettings next = requireSameActTargets(change.appliedTo(current, now), current, checked);
                LiveVoiceSettingsRule.requireReady(current, next, liveVoice, acknowledgements);
                return next;
            },
            write -> {
                recordChange(server, actorEmail, write);
                if (actorEmail != null && LiveVoiceSettingsRule.turnsOn(write.before(), write.after().data())) {
                    liveVoice.acknowledge(actorEmail, acknowledgements);
                }
            });
        events.publishEvent(new FeatureSettingsChanged(featureSettings(saved)));
        if (change.voiceMode() != null) {
            events.publishEvent(new LiveVoiceActivityChanged());
        }
        return saved;
    }

    @Override
    public void contribute(FeatureSettingsEvent.Builder settings) {
        settings.setLive(summary(store.versioned()));
    }

    @EventListener(InstanceCommittedEvent.class)
    public void loadOnCommit() {
        try {
            store.versioned();
        } catch (DatabaseUnavailableException e) {
            log.debug("Skipped loading the live moderation settings while the database is unavailable", e);
        }
    }

    @EventListener(LiveScreeningChanged.class)
    public void screeningChanged() {
        events.publishEvent(new FeatureSettingsChanged(featureSettings(store.versioned())));
    }

    public boolean screeningNotice(LiveModerationSettings settings) {
        if (!settings.chatMode().ingests()) {
            return false;
        }
        return screening.sendsToPublicProvider() || (settings.escalation().enabled() && liveModel.ready().isPresent());
    }

    private LiveSettingsSummary summary(VersionedSettings<LiveModerationSettings> versioned) {
        LiveModerationSettings settings = versioned.data();
        return LiveSettingsSummary.newBuilder()
            .setVersion(versioned.version())
            .setChatMode(LiveModerationProtos.toProto(settings.chatMode()))
            .setVoiceMode(LiveModerationProtos.toProto(settings.voiceMode()))
            .setRulesRevision(rulesRevision(settings))
            .setVoiceScope(LiveModerationProtos.toProto(settings.voice().scope()))
            .setSegmentMinSeconds(SEGMENT_MIN_SECONDS)
            .setSegmentMaxSeconds(SEGMENT_MAX_SECONDS)
            .setScreeningNotice(screeningNotice(settings))
            .build();
    }

    private FeatureSettingsEvent featureSettings(VersionedSettings<LiveModerationSettings> saved) {
        return FeatureSettingsEvent.newBuilder().setLive(summary(saved)).build();
    }

    private void recordChange(Server server, @Nullable String actorEmail, SettingsWrite<LiveModerationSettings> write) {
        LiveModerationField.CHANGES.summary(write.before(), write.after().data())
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary));
    }

    private Set<String> requireReady(LiveModerationSettings current, LiveModerationSettings predicted) {
        Set<String> newlyActing = actTargets(predicted).stream()
            .filter(target -> !current.outcomes().acts(target))
            .collect(Collectors.toSet());
        if (newlyActing.isEmpty()) {
            return newlyActing;
        }
        String fingerprint = calibration.fingerprint(predicted);
        for (String target : newlyActing) {
            if (!readiness.of(target, fingerprint).ready()) {
                throw LiveModerationFailures.outcomeNotReady(target);
            }
        }
        return newlyActing;
    }

    private static LiveModerationSettings requireSameActTargets(LiveModerationSettings requested, LiveModerationSettings current,
                                                                Set<String> checked) {
        for (String target : actTargets(requested)) {
            if (!current.outcomes().acts(target) && !checked.contains(target)) {
                throw LiveModerationFailures.outcomeNotReady(target);
            }
        }
        return requested;
    }

    private static Set<String> actTargets(LiveModerationSettings settings) {
        return settings.outcomes().rules().stream()
            .filter(rule -> rule.mode() == LiveOutcomeMode.ACT)
            .map(LiveOutcomePolicy.OutcomeRule::outcomeTarget)
            .collect(Collectors.toSet());
    }

    private void requireValid(LiveModerationSettingsChange change) {
        LiveRuleDocument rules = change.rules();
        if (rules != null) {
            compiler.compile(rules);
        }
        LiveScreenPolicy screen = change.screen();
        if (screen != null) {
            for (String category : screen.thresholds().keySet()) {
                if (!ScreeningCatalog.MODERATION_CATEGORIES.contains(category)) {
                    throw LiveModerationFailures.limitsInvalid("Unknown screening category " + category);
                }
            }
        }
        LiveEscalationPolicy escalation = change.escalation();
        if (escalation != null && !escalation.limits().withinBounds()) {
            throw LiveModerationFailures.limitsInvalid("The live escalation limits are out of bounds");
        }
        LiveVoicePolicy voice = change.voice();
        if (voice != null && voice.scope() == LiveVoiceScope.EVERYONE && !liveVoice.everyoneAllowed()) {
            throw LiveModerationFailures.limitsInvalid("Live voice moderation of everyone needs a local transcription provider");
        }
        LiveOutcomePolicy outcomes = change.outcomes();
        if (outcomes != null) {
            for (LiveOutcomePolicy.OutcomeRule rule : outcomes.rules()) {
                if (rule.mode() == LiveOutcomeMode.ACT && rule.maxMinutes() == null) {
                    throw LiveModerationFailures.limitsInvalid("An acting outcome needs a mute length");
                }
            }
            long distinct = outcomes.rules().stream().map(LiveOutcomePolicy.OutcomeRule::outcomeTarget).distinct().count();
            if (distinct != outcomes.rules().size()) {
                throw LiveModerationFailures.limitsInvalid("Each outcome can have only one rule");
            }
        }
    }

    private static void requireInGroup(SettingsFieldGroup group, LiveModerationSettingsChange change) {
        for (LiveModerationField field : LiveModerationField.values()) {
            if (field.group() != group && field.requestedIn(change)) {
                throw SettingsFailures.fieldOutsideGroup(field.label());
            }
        }
    }
}
