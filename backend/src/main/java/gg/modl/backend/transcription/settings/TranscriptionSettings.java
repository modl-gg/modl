package gg.modl.backend.transcription.settings;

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
    @Nullable TranscriptionUsageLimits limits,
    @Nullable LiveTranscriptionLimits liveLimits,
    @Nullable TranscriptionPrices prices,
    @Nullable ProcessingAcknowledgements acknowledgements,
    List<String> hintTerms,
    long limitsVersion
) {
    public static final TranscriptionSettings EMPTY =
        new TranscriptionSettings(null, Map.of(), null, null, null, null, List.of(), 0L);

    public TranscriptionSettings {
        connections = connections == null ? Map.of() : Map.copyOf(connections);
        hintTerms = hintTerms == null ? List.of() : List.copyOf(hintTerms);
    }

    public Optional<StoredTranscriptionConnection> connection(String providerId) {
        return Optional.ofNullable(connections.get(providerId));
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
        return new TranscriptionSettings(activeProvider, next, limits, liveLimits, prices, acknowledgements, hintTerms, limitsVersion);
    }

    public TranscriptionSettings withoutConnection(String providerId) {
        Map<String, StoredTranscriptionConnection> next = new LinkedHashMap<>(connections);
        next.remove(providerId);
        return new TranscriptionSettings(providerId.equals(activeProvider) ? null : activeProvider, next, limits, liveLimits, prices,
            acknowledgements, hintTerms, limitsVersion);
    }

    public TranscriptionSettings withActiveProvider(@Nullable String providerId) {
        return new TranscriptionSettings(providerId, connections, limits, liveLimits, prices, acknowledgements, hintTerms,
            limitsVersion);
    }

    public TranscriptionSettings withLimits(TranscriptionUsageLimits nextLimits, LiveTranscriptionLimits nextLive,
                                            TranscriptionPrices nextPrices) {
        if (nextLimits.equals(effectiveLimits()) && nextLive.equals(effectiveLiveLimits()) && nextPrices.equals(effectivePrices())) {
            return this;
        }
        return new TranscriptionSettings(activeProvider, connections, nextLimits, nextLive, nextPrices, acknowledgements, hintTerms,
            limitsVersion + 1);
    }

    public TranscriptionSettings withAcknowledgements(ProcessingAcknowledgements next) {
        return new TranscriptionSettings(activeProvider, connections, limits, liveLimits, prices, next, hintTerms, limitsVersion);
    }

    public TranscriptionSettings withHintTerms(List<String> terms) {
        return new TranscriptionSettings(activeProvider, connections, limits, liveLimits, prices, acknowledgements, terms,
            limitsVersion);
    }

    public record StoredTranscriptionConnection(
        @Nullable String baseUrl,
        @Nullable String apiKey,
        @Nullable String model,
        List<String> languages,
        @Nullable Long verifiedAt,
        @Nullable AiResolvedScope resolvedScope
    ) {
        public static final StoredTranscriptionConnection EMPTY =
            new StoredTranscriptionConnection(null, null, null, List.of(), null, null);

        public StoredTranscriptionConnection {
            languages = languages == null ? List.of() : List.copyOf(languages);
        }

        public StoredTranscriptionConnection withValues(@Nullable String url, @Nullable String key, @Nullable String chosenModel,
                                                        List<String> chosenLanguages) {
            boolean sameTarget = Objects.equals(url, baseUrl) && Objects.equals(key, apiKey) && Objects.equals(chosenModel, model);
            return new StoredTranscriptionConnection(url, key, chosenModel, chosenLanguages, sameTarget ? verifiedAt : null,
                Objects.equals(url, baseUrl) ? resolvedScope : null);
        }

        public StoredTranscriptionConnection verified(long at, @Nullable AiResolvedScope scope) {
            return new StoredTranscriptionConnection(baseUrl, apiKey, model, languages, at, scope == null ? resolvedScope : scope);
        }

        @Override
        public String toString() {
            return "StoredTranscriptionConnection[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model="
                + model + ", languages=" + languages + "]";
        }
    }
}
