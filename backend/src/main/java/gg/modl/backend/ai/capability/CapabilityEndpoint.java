package gg.modl.backend.ai.capability;

import java.net.URI;
import org.jspecify.annotations.Nullable;

public record CapabilityEndpoint<P extends CapabilityProvider>(P provider, URI baseUrl, @Nullable String apiKey,
                                                               @Nullable String model) {
    public String fingerprint() {
        return CapabilityDigest.of(provider.id(), baseUrl.toString(), model == null ? "" : model, apiKey == null ? "" : apiKey);
    }

    @Override
    public String toString() {
        return "CapabilityEndpoint[provider=" + provider.id() + ", baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set")
            + ", model=" + model + "]";
    }
}
