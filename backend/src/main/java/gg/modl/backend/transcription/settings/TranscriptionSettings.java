package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.EndpointVerification;
import gg.modl.backend.ai.capability.StoredEndpoint;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionSettings(
    @Nullable String activeProvider,
    Map<String, StoredTranscriptionConnection> connections,
    Map<String, EndpointVerification> verifications,
    @Nullable TranscriptionUsageLimits limits,
    @Nullable LiveTranscriptionLimits liveLimits,
    @Nullable TranscriptionPrices prices,
    @Nullable ProcessingAcknowledgements acknowledgements,
    List<String> hintTerms,
    long limitsVersion
) {
    public static final TranscriptionSettings EMPTY =
        new TranscriptionSettings(null, Map.of(), Map.of(), null, null, null, null, List.of(), 0L);

    public TranscriptionSettings {
        connections = connections == null ? Map.of() : Map.copyOf(connections);
        verifications = verifications == null ? Map.of() : Map.copyOf(verifications);
        hintTerms = hintTerms == null ? List.of() : List.copyOf(hintTerms);
    }

    public Optional<StoredTranscriptionConnection> connection(String providerId) {
        return Optional.ofNullable(connections.get(providerId));
    }

    public Optional<EndpointVerification> verification(String providerId) {
        return Optional.ofNullable(verifications.get(providerId));
    }

    public TranscriptionUsageLimits effectiveLimits() {
        return limits != null && limits.withinBounds() ? limits : TranscriptionUsageLimits.DEFAULTS;
    }

    public LiveTranscriptionLimits effectiveLiveLimits() {
        return liveLimits != null && liveLimits.withinBounds() ? liveLimits : LiveTranscriptionLimits.DEFAULTS;
    }

    public TranscriptionPrices effectivePrices() {
        return prices == null ? TranscriptionPrices.NONE : prices;
    }

    public ProcessingAcknowledgements effectiveAcknowledgements() {
        return acknowledgements == null ? ProcessingAcknowledgements.NONE : acknowledgements;
    }

    public TranscriptionSettings withConnection(String providerId, StoredTranscriptionConnection connection) {
        Map<String, StoredTranscriptionConnection> next = new LinkedHashMap<>(connections);
        next.put(providerId, connection);
        return new TranscriptionSettings(activeProvider, next, verifications, limits, liveLimits, prices, acknowledgements, hintTerms,
            limitsVersion);
    }

    public TranscriptionSettings withoutConnection(String providerId) {
        Map<String, StoredTranscriptionConnection> next = new LinkedHashMap<>(connections);
        next.remove(providerId);
        Map<String, EndpointVerification> verified = new LinkedHashMap<>(verifications);
        verified.remove(providerId);
        return new TranscriptionSettings(providerId.equals(activeProvider) ? null : activeProvider, next, verified, limits, liveLimits,
            prices, acknowledgements, hintTerms, limitsVersion);
    }

    public TranscriptionSettings withActiveProvider(@Nullable String providerId) {
        return new TranscriptionSettings(providerId, connections, verifications, limits, liveLimits, prices, acknowledgements, hintTerms,
            limitsVersion);
    }

    public TranscriptionSettings withLimits(TranscriptionUsageLimits nextLimits, LiveTranscriptionLimits nextLive,
                                            TranscriptionPrices nextPrices) {
        if (nextLimits.equals(effectiveLimits()) && nextLive.equals(effectiveLiveLimits()) && nextPrices.equals(effectivePrices())) {
            return this;
        }
        return new TranscriptionSettings(activeProvider, connections, verifications, nextLimits, nextLive, nextPrices, acknowledgements,
            hintTerms, limitsVersion + 1);
    }

    public TranscriptionSettings withAcknowledgements(ProcessingAcknowledgements next) {
        return new TranscriptionSettings(activeProvider, connections, verifications, limits, liveLimits, prices, next, hintTerms,
            limitsVersion);
    }

    public TranscriptionSettings withHintTerms(List<String> terms) {
        return new TranscriptionSettings(activeProvider, connections, verifications, limits, liveLimits, prices, acknowledgements, terms,
            limitsVersion);
    }

    public TranscriptionSettings withVerification(String providerId, EndpointVerification verification) {
        Map<String, EndpointVerification> next = new LinkedHashMap<>(verifications);
        next.put(providerId, verification);
        return new TranscriptionSettings(activeProvider, connections, next, limits, liveLimits, prices, acknowledgements, hintTerms,
            limitsVersion);
    }

    public record StoredTranscriptionConnection(
        @Nullable String baseUrl,
        @Nullable String apiKey,
        @Nullable String model,
        List<String> languages,
        @Nullable AiResolvedScope resolvedScope
    ) implements StoredEndpoint {
        public static final StoredTranscriptionConnection EMPTY =
            new StoredTranscriptionConnection(null, null, null, List.of(), null);

        public StoredTranscriptionConnection {
            languages = languages == null ? List.of() : List.copyOf(languages);
        }

        public StoredTranscriptionConnection withValues(@Nullable String url, @Nullable String key, @Nullable String chosenModel,
                                                        List<String> chosenLanguages) {
            return new StoredTranscriptionConnection(url, key, chosenModel, chosenLanguages,
                Objects.equals(url, baseUrl) ? resolvedScope : null);
        }

        public StoredTranscriptionConnection withResolvedScope(AiResolvedScope scope) {
            return new StoredTranscriptionConnection(baseUrl, apiKey, model, languages, scope);
        }

        @Override
        public String toString() {
            return "StoredTranscriptionConnection[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model="
                + model + ", languages=" + languages + "]";
        }
    }
}
