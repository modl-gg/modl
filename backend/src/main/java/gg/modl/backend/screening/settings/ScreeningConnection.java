package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityDigest;
import java.net.URI;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record ScreeningConnection(ScreeningKind kind, URI baseUrl, @Nullable String apiKey, @Nullable String model) {
    public Optional<String> key() {
        return Optional.ofNullable(apiKey);
    }

    public String fingerprint() {
        return CapabilityDigest.of(kind.name(), baseUrl.toString(), model == null ? "" : model, apiKey == null ? "" : apiKey);
    }

    @Override
    public String toString() {
        return "ScreeningConnection[kind=" + kind + ", baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model="
            + model + "]";
    }
}
