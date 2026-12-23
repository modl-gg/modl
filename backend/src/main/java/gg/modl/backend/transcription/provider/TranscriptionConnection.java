package gg.modl.backend.transcription.provider;

import gg.modl.backend.ai.capability.CapabilityDigest;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionConnection(
    TranscriptionProviderDefinition provider,
    URI baseUrl,
    @Nullable String apiKey,
    @Nullable String model,
    List<String> languages
) {
    public TranscriptionConnection {
        languages = List.copyOf(languages);
    }

    public Optional<String> key() {
        return Optional.ofNullable(apiKey);
    }

    public String fingerprint() {
        return CapabilityDigest.of(provider.id(), baseUrl.toString(), model == null ? "" : model, apiKey == null ? "" : apiKey);
    }

    public String credentialFingerprint() {
        return CapabilityDigest.of(provider.id(), baseUrl.toString(), apiKey == null ? "" : apiKey);
    }

    @Override
    public String toString() {
        return "TranscriptionConnection[provider=" + provider.id() + ", baseUrl=" + baseUrl + ", apiKey="
            + (apiKey == null ? "none" : "set") + ", model=" + model + ", languages=" + languages + "]";
    }
}
