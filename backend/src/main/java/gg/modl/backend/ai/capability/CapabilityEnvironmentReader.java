package gg.modl.backend.ai.capability;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class CapabilityEnvironmentReader {
    private final Environment environment;

    public CapabilityEnvironmentReader(Environment environment) {
        this.environment = environment;
    }

    public CapabilityEnvironment read(AiCapability capability) {
        String provider = value(capability.providerProperty());
        String apiKey = value(capability.property("api-key"));
        Optional<AiCapability.KeyAlias> alias = capability.keyAlias();
        if (apiKey == null && alias.isPresent()) {
            String aliasKey = value(capability.property(alias.get().property()));
            if (aliasKey != null && (provider == null || provider.equals(alias.get().provider()))) {
                provider = alias.get().provider();
                apiKey = aliasKey;
            }
        }
        return new CapabilityEnvironment(provider, apiKey, value(capability.property("model")), value(capability.property("base-url")));
    }

    @Nullable
    private String value(String property) {
        String raw = environment.getProperty(property);
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
