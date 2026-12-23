package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettings.StoredTranscriptionConnection;
import java.net.URI;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class TranscriptionConnectionResolver {
    private final CapabilityEnvironment environment;
    private final TranscriptionProviderCatalog catalog;
    private final AiBaseUrlPolicy baseUrlPolicy;

    public TranscriptionConnectionResolver(CapabilityEnvironment environment, TranscriptionProviderCatalog catalog,
                                           AiBaseUrlPolicy baseUrlPolicy) {
        this.environment = environment;
        this.catalog = catalog;
        this.baseUrlPolicy = baseUrlPolicy;
    }

    public Managed managed() {
        return environment.managed();
    }

    @Nullable
    public String environmentProvider() {
        return environment.provider();
    }

    public TranscriptionConnectionState resolve(TranscriptionSettings stored) {
        String environmentProvider = environment.provider();
        if (environmentProvider == null) {
            if (environment.anySet()) {
                return failed(Readiness.CONFIG_PROVIDER_MISSING);
            }
            return catalog.find(stored.activeProvider())
                .map(provider -> effective(provider, stored))
                .orElseGet(() -> failed(Readiness.NOT_CONFIGURED));
        }
        return catalog.find(environmentProvider)
            .map(provider -> effective(provider, stored))
            .orElseGet(() -> failed(Readiness.CONFIG_PROVIDER_UNKNOWN));
    }

    public TranscriptionConnectionState effective(TranscriptionProviderDefinition provider, TranscriptionSettings stored) {
        boolean managedProvider = provider.id().equals(environment.provider());
        Managed managed = managedProvider ? environment.managed() : Managed.NONE;
        StoredTranscriptionConnection saved = stored.connection(provider.id()).orElse(StoredTranscriptionConnection.EMPTY);
        URI baseUrl = baseUrl(provider, saved, managedProvider);
        if (baseUrl == null) {
            return new TranscriptionConnectionState(Readiness.BASE_URL_INVALID, provider, Optional.empty(), managed);
        }
        String key = managedProvider ? environment.apiKey() : storedKeyFor(saved, baseUrl);
        String model = managedProvider && environment.model() != null ? environment.model() : saved.model();
        TranscriptionConnection connection = new TranscriptionConnection(provider, baseUrl, key, model, saved.languages());
        return new TranscriptionConnectionState(readiness(provider, connection), provider, Optional.of(connection), managed);
    }

    @Nullable
    private URI baseUrl(TranscriptionProviderDefinition provider, StoredTranscriptionConnection saved, boolean managedProvider) {
        if (managedProvider) {
            if (environment.baseUrl() != null) {
                return baseUrlPolicy.check(environment.baseUrl()).validUrl().orElse(null);
            }
            return provider.baseUrl().orElse(null);
        }
        if (saved.baseUrl() != null) {
            return baseUrlPolicy.check(saved.baseUrl()).validUrl()
                .filter(url -> provider.editableBaseUrl() || provider.offers(url))
                .orElse(null);
        }
        return provider.baseUrl().orElse(null);
    }

    @Nullable
    private static String storedKeyFor(StoredTranscriptionConnection saved, URI baseUrl) {
        return saved.apiKey() != null && Objects.equals(saved.baseUrl(), baseUrl.toString()) ? saved.apiKey() : null;
    }

    private static Readiness readiness(TranscriptionProviderDefinition provider, TranscriptionConnection connection) {
        if (provider.requiresKey() && connection.apiKey() == null) {
            return Readiness.KEY_MISSING;
        }
        if (connection.apiKey() != null && !TranscriptionCredentialRules.validKey(connection.apiKey())) {
            return Readiness.KEY_MISSING;
        }
        if (!TranscriptionCredentialRules.validModel(provider, connection.model())) {
            return Readiness.MODEL_MISSING;
        }
        return Readiness.READY;
    }

    private TranscriptionConnectionState failed(Readiness readiness) {
        return new TranscriptionConnectionState(readiness, null, Optional.empty(), environment.managed());
    }
}
