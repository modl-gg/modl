package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.capability.EndpointResolution;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import java.util.Optional;

public record ScreeningConnectionState(Readiness readiness, ScreeningKind kind, Optional<ScreeningConnection> connection,
                                       Managed managed) {
    static ScreeningConnectionState of(EndpointResolution<ScreeningProvider> resolution) {
        ScreeningKind kind = resolution.provider() == null ? ScreeningKind.NONE : resolution.provider().kind();
        return new ScreeningConnectionState(resolution.readiness(), kind, resolution.endpoint().map(ScreeningConnection::of),
            resolution.managed());
    }

    public Optional<ScreeningConnection> ready() {
        return readiness == Readiness.READY ? connection : Optional.empty();
    }
}
