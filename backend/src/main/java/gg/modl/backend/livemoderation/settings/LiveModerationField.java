package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.FieldChanges;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public enum LiveModerationField {
    CHAT_MODE(SettingsFieldGroup.DATA_FLOW, "live chat mode", LiveModerationSettings::chatMode, LiveModerationSettingsChange::chatMode),
    VOICE_MODE(SettingsFieldGroup.DATA_FLOW, "live voice mode", LiveModerationSettings::voiceMode,
        LiveModerationSettingsChange::voiceMode),
    RULES(SettingsFieldGroup.POLICY, "chat rules", LiveModerationSettings::rules, LiveModerationSettingsChange::rules),
    SCREEN(SettingsFieldGroup.POLICY, "screening thresholds", LiveModerationSettings::screen, LiveModerationSettingsChange::screen),
    ESCALATION(SettingsFieldGroup.POLICY, "escalation", LiveModerationSettings::escalation, LiveModerationSettingsChange::escalation),
    OUTCOMES(SettingsFieldGroup.POLICY, "outcomes", LiveModerationSettings::outcomes, LiveModerationSettingsChange::outcomes),
    RAID(SettingsFieldGroup.POLICY, "raid controls", LiveModerationSettings::raid, LiveModerationSettingsChange::raid),
    VOICE(SettingsFieldGroup.DATA_FLOW, "live voice scope", LiveModerationSettings::voice, LiveModerationSettingsChange::voice);

    static final FieldChanges<LiveModerationSettings> CHANGES = changes();

    private final SettingsFieldGroup group;
    private final String label;
    private final Function<LiveModerationSettings, Object> stored;
    private final Function<LiveModerationSettingsChange, @Nullable Object> requested;

    LiveModerationField(SettingsFieldGroup group, String label, Function<LiveModerationSettings, Object> stored,
                        Function<LiveModerationSettingsChange, @Nullable Object> requested) {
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

    boolean requestedIn(LiveModerationSettingsChange change) {
        return requested.apply(change) != null;
    }

    private static FieldChanges<LiveModerationSettings> changes() {
        FieldChanges.Builder<LiveModerationSettings> builder = FieldChanges.summarizedAs("Changed live moderation settings: ");
        for (LiveModerationField field : values()) {
            builder.compare(field.label, field.stored);
        }
        return builder.build();
    }
}
