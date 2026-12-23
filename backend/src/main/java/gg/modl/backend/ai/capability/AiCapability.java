package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.provider.AiProviderCatalog;
import gg.modl.backend.settings.data.SettingsType;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum AiCapability {
    CHAT(SettingsType.AI_PROVIDER, SettingsType.AI_USAGE, "modl.ai", "provider", "AI", "AI",
        new KeyAlias("gemini-api-key", AiProviderCatalog.GEMINI)),
    TRANSCRIPTION(SettingsType.TRANSCRIPTION_PROVIDER, SettingsType.TRANSCRIPTION_USAGE, "modl.transcription", "provider",
        "TRANSCRIPTION", "transcription", null),
    SCREENING(SettingsType.SCREENING_PROVIDER, SettingsType.LIVE_USAGE, "modl.screening", "kind", "SCREENING", "screening", null);

    private final SettingsType connectionDocument;
    private final SettingsType ledgerDocument;
    private final String propertyPrefix;
    private final String providerProperty;
    private final String codePrefix;
    private final String noun;
    @Nullable
    private final KeyAlias keyAlias;

    AiCapability(SettingsType connectionDocument, SettingsType ledgerDocument, String propertyPrefix, String providerProperty,
                 String codePrefix, String noun, @Nullable KeyAlias keyAlias) {
        this.connectionDocument = connectionDocument;
        this.ledgerDocument = ledgerDocument;
        this.propertyPrefix = propertyPrefix;
        this.providerProperty = providerProperty;
        this.codePrefix = codePrefix;
        this.noun = noun;
        this.keyAlias = keyAlias;
    }

    public SettingsType connectionDocument() {
        return connectionDocument;
    }

    public SettingsType ledgerDocument() {
        return ledgerDocument;
    }

    public String providerUnknownCode() {
        return codePrefix + "_PROVIDER_UNKNOWN";
    }

    public String notReadyCode() {
        return codePrefix + "_NOT_READY";
    }

    public String managedByConfigCode() {
        return codePrefix + "_MANAGED_BY_CONFIG";
    }

    public String noun() {
        return noun;
    }

    String property(String name) {
        return propertyPrefix + "." + name;
    }

    String providerProperty() {
        return property(providerProperty);
    }

    Optional<KeyAlias> keyAlias() {
        return Optional.ofNullable(keyAlias);
    }

    record KeyAlias(String property, String provider) {
    }
}
