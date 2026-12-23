package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record EndpointResolution<P extends CapabilityProvider>(Readiness readiness, @Nullable P provider,
                                                               Optional<CapabilityEndpoint<P>> endpoint, Managed managed) {
    public Optional<CapabilityEndpoint<P>> ready() {
        return readiness == Readiness.READY ? endpoint : Optional.empty();
    }

    public Optional<String> fingerprint() {
        return ready().map(CapabilityEndpoint::fingerprint);
    }
}
