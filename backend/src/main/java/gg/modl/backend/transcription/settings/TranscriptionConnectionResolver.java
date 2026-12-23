package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEndpoint;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.EndpointResolution;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.TranscriptionSettings.StoredTranscriptionConnection;
import java.util.List;

public final class TranscriptionConnectionResolver {
    private final CapabilityEndpoints<TranscriptionProviderDefinition> endpoints;

    public TranscriptionConnectionResolver(CapabilityEnvironment environment, TranscriptionProviderCatalog catalog,
                                           AiBaseUrlPolicy baseUrlPolicy) {
        this.endpoints = new CapabilityEndpoints<>(AiCapability.TRANSCRIPTION, environment, catalog, baseUrlPolicy);
    }

    public CapabilityEndpoints<TranscriptionProviderDefinition> endpoints() {
        return endpoints;
    }

    public TranscriptionConnectionState resolve(TranscriptionSettings stored) {
        return state(endpoints.resolve(stored.activeProvider(), stored::connection), stored);
    }

    public TranscriptionConnectionState effective(TranscriptionProviderDefinition provider, TranscriptionSettings stored) {
        return state(endpoints.effective(provider, stored.connection(provider.id())), stored);
    }

    static TranscriptionConnection connectionOf(CapabilityEndpoint<TranscriptionProviderDefinition> endpoint, List<String> languages) {
        return new TranscriptionConnection(endpoint.provider(), endpoint.baseUrl(), endpoint.apiKey(), endpoint.model(), languages);
    }

    private static TranscriptionConnectionState state(EndpointResolution<TranscriptionProviderDefinition> resolution,
                                                      TranscriptionSettings stored) {
        return new TranscriptionConnectionState(resolution.readiness(), resolution.provider(),
            resolution.endpoint().map(endpoint -> connectionOf(endpoint, stored.connection(endpoint.provider().id())
                .map(StoredTranscriptionConnection::languages).orElse(List.of()))),
            resolution.managed());
    }
}
