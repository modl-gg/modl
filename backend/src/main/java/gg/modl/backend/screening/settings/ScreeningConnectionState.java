package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import java.util.Optional;

public record ScreeningConnectionState(Readiness readiness, ScreeningKind kind, Optional<ScreeningConnection> connection,
                                       Managed managed) {
    public Optional<ScreeningConnection> ready() {
        return readiness == Readiness.READY ? connection : Optional.empty();
    }
}
