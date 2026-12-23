package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionConnectionState(
    Readiness readiness,
    @Nullable TranscriptionProviderDefinition provider,
    Optional<TranscriptionConnection> connection,
    Managed managed
) {
    public Optional<TranscriptionConnection> ready() {
        return readiness == Readiness.READY ? connection : Optional.empty();
    }
}
