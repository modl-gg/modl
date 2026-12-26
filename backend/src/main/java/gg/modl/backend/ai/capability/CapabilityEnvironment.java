package gg.modl.backend.ai.capability;

import gg.modl.backend.infrastructure.util.TextValues;
import org.jspecify.annotations.Nullable;

public record CapabilityEnvironment(@Nullable String provider, @Nullable String apiKey, @Nullable String model,
                                    @Nullable String baseUrl) {
    public static final CapabilityEnvironment NONE = new CapabilityEnvironment(null, null, null, null);

    public CapabilityEnvironment {
        provider = TextValues.trimmedOrNull(provider);
        apiKey = TextValues.trimmedOrNull(apiKey);
        model = TextValues.trimmedOrNull(model);
        baseUrl = TextValues.trimmedOrNull(baseUrl);
    }

    public boolean anySet() {
        return provider != null || apiKey != null || model != null || baseUrl != null;
    }

    public Managed managed() {
        return new Managed(provider != null, apiKey != null, model != null, baseUrl != null || apiKey != null);
    }

    @Override
    public String toString() {
        return "CapabilityEnvironment[provider=" + provider + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model=" + model
            + ", baseUrl=" + baseUrl + "]";
    }

    public record Managed(boolean provider, boolean apiKey, boolean model, boolean baseUrl) {
        public static final Managed NONE = new Managed(false, false, false, false);

        public boolean any() {
            return provider || apiKey || model || baseUrl;
        }
    }
}
