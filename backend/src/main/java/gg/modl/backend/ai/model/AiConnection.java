package gg.modl.backend.ai.model;

import gg.modl.backend.ai.capability.CapabilityDigest;
import org.jspecify.annotations.Nullable;
import java.net.URI;
import java.util.Optional;

public record AiConnection(
    AiProviderDefinition provider,
    URI baseUrl,
    @Nullable String apiKey,
    @Nullable String model,
    @Nullable AiRequestShape shape
) {
    public Optional<String> key() {
        return Optional.ofNullable(apiKey);
    }

    public Optional<String> chosenModel() {
        return Optional.ofNullable(model);
    }

    public AiConnection withShape(@Nullable AiRequestShape requestShape) {
        return new AiConnection(provider, baseUrl, apiKey, model, requestShape);
    }

    public AiConnection withModel(String chosen) {
        return new AiConnection(provider, baseUrl, apiKey, chosen, chosen.equals(model) ? shape : null);
    }

    public String fingerprint() {
        return digest(provider.id(), baseUrl.toString(), model == null ? "" : model, apiKey == null ? "" : apiKey);
    }

    public String credentialFingerprint() {
        return digest(provider.id(), baseUrl.toString(), apiKey == null ? "" : apiKey);
    }

    @Override
    public String toString() {
        return "AiConnection[provider=" + provider.id() + ", baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set")
            + ", model=" + model + ", shape=" + shape + "]";
    }

    private static String digest(String... parts) {
        return CapabilityDigest.of(parts);
    }
}
