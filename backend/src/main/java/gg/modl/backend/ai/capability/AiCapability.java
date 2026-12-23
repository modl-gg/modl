package gg.modl.backend.ai.capability;

import gg.modl.backend.settings.data.SettingsType;

public enum AiCapability {
    CHAT(SettingsType.AI_PROVIDER, SettingsType.AI_USAGE, "modl.ai", "provider"),
    TRANSCRIPTION(SettingsType.TRANSCRIPTION_PROVIDER, SettingsType.TRANSCRIPTION_USAGE, "modl.transcription", "provider"),
    SCREENING(SettingsType.SCREENING_PROVIDER, SettingsType.LIVE_USAGE, "modl.screening", "kind");

    private final SettingsType connectionDocument;
    private final SettingsType ledgerDocument;
    private final String propertyPrefix;
    private final String providerProperty;

    AiCapability(SettingsType connectionDocument, SettingsType ledgerDocument, String propertyPrefix, String providerProperty) {
        this.connectionDocument = connectionDocument;
        this.ledgerDocument = ledgerDocument;
        this.propertyPrefix = propertyPrefix;
        this.providerProperty = providerProperty;
    }

    public SettingsType connectionDocument() {
        return connectionDocument;
    }

    public SettingsType ledgerDocument() {
        return ledgerDocument;
    }

    String property(String name) {
        return propertyPrefix + "." + name;
    }

    String providerProperty() {
        return property(providerProperty);
    }
}
