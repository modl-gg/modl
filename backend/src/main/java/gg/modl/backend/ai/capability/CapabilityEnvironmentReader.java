package gg.modl.backend.ai.capability;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class CapabilityEnvironmentReader {
    private final Environment environment;

    public CapabilityEnvironmentReader(Environment environment) {
        this.environment = environment;
    }

    public CapabilityEnvironment read(AiCapability capability) {
        return new CapabilityEnvironment(
            environment.getProperty(capability.providerProperty()),
            environment.getProperty(capability.property("api-key")),
            environment.getProperty(capability.property("model")),
            environment.getProperty(capability.property("base-url")));
    }
}
