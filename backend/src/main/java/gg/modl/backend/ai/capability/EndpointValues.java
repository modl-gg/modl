package gg.modl.backend.ai.capability;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record EndpointValues(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model) {
    public boolean sameAs(StoredEndpoint stored) {
        return Objects.equals(baseUrl, stored.baseUrl()) && Objects.equals(apiKey, stored.apiKey()) && Objects.equals(model, stored.model());
    }

    @Override
    public String toString() {
        return "EndpointValues[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model=" + model + "]";
    }
}
