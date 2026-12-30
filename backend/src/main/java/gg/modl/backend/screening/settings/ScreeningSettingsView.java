package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record ScreeningSettingsView(
    ScreeningKind kind,
    boolean hasModerationApiKey,
    @Nullable String guardBaseUrl,
    boolean hasGuardKey,
    @Nullable String guardModel,
    @Nullable String aiModel,
    @Nullable Instant verifiedAt,
    @Nullable AiResolvedScope resolvedScope,
    Managed managed,
    Readiness readiness,
    ScreenUsageLimits limits,
    long limitsVersion,
    ProcessingAcknowledgements acknowledgements,
    Set<AcknowledgementKind> acknowledgementKinds,
    List<String> categories
) {
}
