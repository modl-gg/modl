package gg.modl.backend.transcription.provider;

import gg.modl.backend.ai.capability.CapabilityEndpoint;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionConnection(CapabilityEndpoint<TranscriptionProviderDefinition> endpoint, List<String> languages) {
    public TranscriptionConnection {
        languages = List.copyOf(languages);
    }

    public TranscriptionConnection(TranscriptionProviderDefinition provider, URI baseUrl, @Nullable String apiKey,
                                   @Nullable String model, List<String> languages) {
        this(new CapabilityEndpoint<>(provider, baseUrl, apiKey, model), languages);
    }

    public TranscriptionProviderDefinition provider() {
        return endpoint.provider();
    }

    public URI baseUrl() {
        return endpoint.baseUrl();
    }

    @Nullable
    public String apiKey() {
        return endpoint.apiKey();
    }

    @Nullable
    public String model() {
        return endpoint.model();
    }

    public Optional<String> key() {
        return Optional.ofNullable(endpoint.apiKey());
    }

    public String fingerprint() {
        return endpoint.fingerprint();
    }

    @Override
    public String toString() {
        return "TranscriptionConnection[endpoint=" + endpoint + ", languages=" + languages + "]";
    }
}
