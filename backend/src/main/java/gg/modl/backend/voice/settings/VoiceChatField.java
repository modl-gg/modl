package gg.modl.backend.voice.settings;

import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.FieldChanges;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public enum VoiceChatField {
    VOICE_MUTES(SettingsFieldGroup.POLICY, "voice mutes", VoiceChatSettings::voiceMutes, VoiceChatSettingsChange::voiceMutes),
    EVIDENCE_ENABLED(SettingsFieldGroup.DATA_FLOW, "voice evidence", VoiceChatSettings::evidenceEnabled,
        VoiceChatSettingsChange::evidenceEnabled),
    BUFFER_EVERYONE(SettingsFieldGroup.DATA_FLOW, "buffer every player", VoiceChatSettings::bufferEveryone,
        VoiceChatSettingsChange::bufferEveryone),
    WINDOW_SECONDS(SettingsFieldGroup.DATA_FLOW, "buffer window", VoiceChatSettings::windowSeconds,
        VoiceChatSettingsChange::windowSeconds),
    CONTEXT_SPEAKERS(SettingsFieldGroup.DATA_FLOW, "context speakers", VoiceChatSettings::contextSpeakers,
        VoiceChatSettingsChange::contextSpeakers),
    MAX_CONTEXT_SPEAKERS(SettingsFieldGroup.DATA_FLOW, "context speaker limit", VoiceChatSettings::maxContextSpeakers,
        VoiceChatSettingsChange::maxContextSpeakers),
    MEMORY_SHARE_MB(SettingsFieldGroup.POLICY, "voice memory share", VoiceChatSettings::memoryShareMb,
        VoiceChatSettingsChange::memoryShareMb),
    CLIP_SECONDS(SettingsFieldGroup.POLICY, "clip length", VoiceChatSettings::clipSeconds,
        VoiceChatSettingsChange::clipSeconds),
    PRIVACY_CONTACT(SettingsFieldGroup.DATA_FLOW, "privacy contact", VoiceChatSettings::privacyContact,
        VoiceChatSettingsChange::privacyContact);

    static final FieldChanges<VoiceChatSettings> CHANGES = changes();

    private final SettingsFieldGroup group;
    private final String label;
    private final Function<VoiceChatSettings, Object> stored;
    private final Function<VoiceChatSettingsChange, @Nullable Object> requested;

    VoiceChatField(SettingsFieldGroup group, String label, Function<VoiceChatSettings, Object> stored,
                   Function<VoiceChatSettingsChange, @Nullable Object> requested) {
        this.group = group;
        this.label = label;
        this.stored = stored;
        this.requested = requested;
    }

    public SettingsFieldGroup group() {
        return group;
    }

    public String label() {
        return label;
    }

    boolean requestedIn(VoiceChatSettingsChange change) {
        return requested.apply(change) != null;
    }

    private static FieldChanges<VoiceChatSettings> changes() {
        FieldChanges.Builder<VoiceChatSettings> builder = FieldChanges.summarizedAs("Changed voice chat settings: ");
        for (VoiceChatField field : values()) {
            builder.compare(field.label, field.stored);
        }
        return builder.compare("voice evidence acknowledgement", VoiceChatSettings::evidenceAcknowledgement).build();
    }
}
