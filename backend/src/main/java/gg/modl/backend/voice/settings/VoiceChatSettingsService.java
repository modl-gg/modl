package gg.modl.backend.voice.settings;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.network.FeatureSettingsChanged;
import gg.modl.backend.network.FeatureSettingsContributor;
import gg.modl.backend.punishment.enforcement.MuteRuleChangePublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.SettingsFailures;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.voice.settings.VoiceNumberSetting;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceChatSettingsService implements FeatureSettingsContributor, VoiceMutePolicy {
    private static final String EVIDENCE_ACKNOWLEDGEMENT = "voice evidence";

    private final VoiceChatSettingsStore store;
    private final PanelActionAuditor auditor;
    private final AuditActors auditActors;
    private final MuteRuleChangePublisher muteRuleChanges;
    private final LiveVoiceActivity liveVoice;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final ScheduledDatabaseJobs jobs;

    public VersionedSettings<VoiceChatSettings> view() {
        return store.versioned();
    }

    public VersionedSettings<VoiceChatSettings> update(Server server, @Nullable String actorEmail, SettingsFieldGroup group,
                                                       long expectedVersion, VoiceChatSettingsChange change) {
        requireInGroup(group, change);
        requireValid(change);
        long now = clock.millis();
        VoiceEvidenceAcknowledgement acknowledgement = change.acknowledgesEvidence()
            ? new VoiceEvidenceAcknowledgement(VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION,
                auditActors.account(server, actorEmail).displayName(), now)
            : null;
        VersionedSettings<VoiceChatSettings> saved = store.updateExpecting(expectedVersion,
            current -> requireConsistent(group, change.appliedTo(current, acknowledgement, now)),
            write -> recordChange(server, actorEmail, write));
        events.publishEvent(new FeatureSettingsChanged(featureSettings(saved)));
        return saved;
    }

    @Override
    public void contribute(FeatureSettingsEvent.Builder settings) {
        settings.setVoice(VoiceSettingsProtos.toServers(store.versioned(), liveVoice.active()));
    }

    @Override
    public boolean voiceMutesEnforced() {
        return store.versioned().data().voiceMutes().enforced();
    }

    @EventListener(LiveVoiceActivityChanged.class)
    public void liveVoiceActivityChanged() {
        events.publishEvent(new FeatureSettingsChanged(featureSettings(store.versioned())));
    }

    @EventListener(InstanceCommittedEvent.class)
    public void loadOnCommit() {
        jobs.run("Loading the voice chat settings", store::versioned);
    }

    private void recordChange(Server server, @Nullable String actorEmail, SettingsWrite<VoiceChatSettings> write) {
        VoiceChatSettings after = write.after().data();
        VoiceChatField.CHANGES.summary(write.before(), after)
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary));
        if (write.before().voiceMutes() != after.voiceMutes()) {
            muteRuleChanges.afterCommit(server);
        }
    }

    private FeatureSettingsEvent featureSettings(VersionedSettings<VoiceChatSettings> saved) {
        return FeatureSettingsEvent.newBuilder().setVoice(VoiceSettingsProtos.toServers(saved, liveVoice.active())).build();
    }

    private static void requireInGroup(SettingsFieldGroup group, VoiceChatSettingsChange change) {
        if (group == SettingsFieldGroup.DATA_FLOW) {
            return;
        }
        for (VoiceChatField field : VoiceChatField.values()) {
            if (field.group() != group && field.requestedIn(change)) {
                throw SettingsFailures.fieldOutsideGroup(field.label());
            }
        }
        if (change.acknowledgesEvidence()) {
            throw SettingsFailures.fieldOutsideGroup("The voice evidence acknowledgement");
        }
    }

    private static void requireValid(VoiceChatSettingsChange change) {
        requireAccepted(VoiceNumberSetting.WINDOW_SECONDS, change.windowSeconds());
        requireAccepted(VoiceNumberSetting.MAX_CONTEXT_SPEAKERS, change.maxContextSpeakers());
        requireAccepted(VoiceNumberSetting.MEMORY_SHARE_MB, change.memoryShareMb());
        requireAccepted(VoiceNumberSetting.CLIP_SECONDS, change.clipSeconds());
        String contact = change.privacyContact();
        if (contact != null && TextLimits.exceeds(contact.strip(), VoiceChatSettings.PRIVACY_CONTACT_MAX_LENGTH)) {
            throw new ValidationException("The privacy contact must have at most "
                + VoiceChatSettings.PRIVACY_CONTACT_MAX_LENGTH + " characters");
        }
        Integer revision = change.evidenceAcknowledgementRevision();
        if (revision != null && revision != VoiceEvidenceAcknowledgement.CURRENT_TEXT_REVISION) {
            throw SettingsFailures.acknowledgementRequired(EVIDENCE_ACKNOWLEDGEMENT);
        }
    }

    private static VoiceChatSettings requireConsistent(SettingsFieldGroup group, VoiceChatSettings requested) {
        if (requested.clipSeconds() > requested.windowSeconds()) {
            throw new ValidationException("The clip length must not be longer than the buffer window");
        }
        if (group == SettingsFieldGroup.DATA_FLOW && requested.evidenceEnabled() && !requested.evidenceAcknowledged()) {
            throw SettingsFailures.acknowledgementRequired(EVIDENCE_ACKNOWLEDGEMENT);
        }
        return requested;
    }

    private static void requireAccepted(VoiceNumberSetting setting, @Nullable Integer value) {
        if (value != null && !setting.accepts(value)) {
            throw new ValidationException(setting.outOfBoundsMessage());
        }
    }
}
