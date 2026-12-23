package gg.modl.backend.ai.capability;

import org.jspecify.annotations.Nullable;

public record CapabilityEnvironment(@Nullable String provider, @Nullable String apiKey, @Nullable String model,
                                    @Nullable String baseUrl) {
    public static final CapabilityEnvironment NONE = new CapabilityEnvironment(null, null, null, null);

    public CapabilityEnvironment {
        provider = trimToNull(provider);
        apiKey = trimToNull(apiKey);
        model = trimToNull(model);
        baseUrl = trimToNull(baseUrl);
    }

    public boolean anySet() {
        return provider != null || apiKey != null || model != null || baseUrl != null;
    }

    public Managed managed() {
        return new Managed(provider != null || apiKey != null, apiKey != null, model != null, baseUrl != null || apiKey != null);
    }

    @Override
    public String toString() {
        return "CapabilityEnvironment[provider=" + provider + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model=" + model
            + ", baseUrl=" + baseUrl + "]";
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record Managed(boolean provider, boolean apiKey, boolean model, boolean baseUrl) {
        public static final Managed NONE = new Managed(false, false, false, false);

        public boolean any() {
            return provider || apiKey || model || baseUrl;
        }
    }
}
