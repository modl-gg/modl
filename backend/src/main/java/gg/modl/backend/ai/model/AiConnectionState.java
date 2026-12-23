package gg.modl.backend.ai.model;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import org.jspecify.annotations.Nullable;
import java.util.Optional;

public record AiConnectionState(
    Readiness readiness,
    @Nullable AiProviderDefinition provider,
    Optional<AiConnection> connection,
    Managed managed,
    AiUsageLimits limits
) {
    public Optional<AiConnection> ready() {
        return readiness == Readiness.READY ? connection : Optional.empty();
    }

    public enum Readiness {
        READY,
        NOT_CONFIGURED,
        KEY_MISSING,
        MODEL_MISSING,
        BASE_URL_INVALID,
        CONFIG_PROVIDER_MISSING,
        CONFIG_PROVIDER_UNKNOWN
    }
}
