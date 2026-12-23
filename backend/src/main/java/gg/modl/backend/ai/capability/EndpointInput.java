package gg.modl.backend.ai.capability;

import org.jspecify.annotations.Nullable;

public record EndpointInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model) {
    public static final EndpointInput UNCHANGED = new EndpointInput(null, null, null);

    @Override
    public String toString() {
        return "EndpointInput[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "absent" : "given") + ", model=" + model + "]";
    }
}
