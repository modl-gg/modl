package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.CapabilityEnvironment.Managed;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnectionState.Readiness;
import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record TranscriptionSettingsView(
    List<TranscriptionProviderDefinition> providers,
    @Nullable String activeProvider,
    List<ConnectionInfo> connections,
    Managed managed,
    Readiness readiness,
    TranscriptionUsageLimits limits,
    LiveTranscriptionLimits liveLimits,
    TranscriptionPrices prices,
    ProcessingAcknowledgements acknowledgements,
    Set<AcknowledgementKind> acknowledgementKinds,
    List<String> hintTerms,
    long limitsVersion
) {
    public record ConnectionInfo(
        String provider,
        String baseUrl,
        boolean hasApiKey,
        @Nullable String model,
        List<String> languages,
        @Nullable Instant verifiedAt,
        @Nullable AiResolvedScope resolvedScope
    ) {
    }
}
