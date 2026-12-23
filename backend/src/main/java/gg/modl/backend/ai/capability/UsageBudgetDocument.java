package gg.modl.backend.ai.capability;

import gg.modl.backend.settings.data.SettingsType;

public enum UsageBudgetDocument {
    AI_USAGE(SettingsType.AI_USAGE),
    TRANSCRIPTION_USAGE(SettingsType.TRANSCRIPTION_USAGE),
    LIVE_USAGE(SettingsType.LIVE_USAGE);

    private final SettingsType settingsType;

    UsageBudgetDocument(SettingsType settingsType) {
        this.settingsType = settingsType;
    }

    public SettingsType settingsType() {
        return settingsType;
    }
}
