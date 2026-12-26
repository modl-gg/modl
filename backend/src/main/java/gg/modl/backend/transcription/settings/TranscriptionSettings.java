package gg.modl.backend.transcription.settings;

import gg.modl.backend.ai.capability.EndpointVerification;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.capability.ScopeRecords;
import gg.modl.backend.ai.capability.StoredEndpoint;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record TranscriptionSettings(
    @Nullable String activeProvider,
    Map<String, StoredTranscriptionConnection> connections,
    Map<String, EndpointVerification> verifications,
    Map<String, RecordedScope> scopes,
    @Nullable TranscriptionUsageLimits limits,
    @Nullable LiveTranscriptionLimits liveLimits,
    @Nullable TranscriptionPrices prices,
    @Nullable ProcessingAcknowledgements acknowledgements,
    List<String> hintTerms,
    long limitsVersion,
    Map<String, String> unscoredConnections
) implements ScopeRecords<TranscriptionSettings> {
    public static final TranscriptionSettings EMPTY =
        new TranscriptionSettings(null, Map.of(), Map.of(), Map.of(), null, null, null, null, List.of(), 0L, Map.of());

    public TranscriptionSettings {
        connections = connections == null ? Map.of() : Map.copyOf(connections);
        verifications = verifications == null ? Map.of() : Map.copyOf(verifications);
        scopes = scopes == null ? Map.of() : Map.copyOf(scopes);
        hintTerms = hintTerms == null ? List.of() : List.copyOf(hintTerms);
        unscoredConnections = unscoredConnections == null ? Map.of() : Map.copyOf(unscoredConnections);
    }

    public Optional<StoredTranscriptionConnection> connection(String providerId) {
        return Optional.ofNullable(connections.get(providerId));
    }

    public Optional<EndpointVerification> verification(String providerId) {
        return Optional.ofNullable(verifications.get(providerId));
    }

    @Override
    public Optional<RecordedScope> scope(String providerId) {
        return Optional.ofNullable(scopes.get(providerId));
    }

    @Override
    public TranscriptionSettings withScope(String providerId, RecordedScope scope) {
        Map<String, RecordedScope> next = new LinkedHashMap<>(scopes);
        next.put(providerId, scope);
        return new TranscriptionSettings(activeProvider, connections, verifications, next, limits, liveLimits, prices,
            acknowledgements, hintTerms, limitsVersion, unscoredConnections);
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
        return new TranscriptionSettings(activeProvider, next, verifications, scopes, limits, liveLimits, prices, acknowledgements,
            hintTerms, limitsVersion, unscoredConnections);
    }

    public TranscriptionSettings withoutConnection(String providerId) {
        Map<String, StoredTranscriptionConnection> next = new LinkedHashMap<>(connections);
        next.remove(providerId);
        Map<String, EndpointVerification> verified = new LinkedHashMap<>(verifications);
        verified.remove(providerId);
        Map<String, RecordedScope> remaining = new LinkedHashMap<>(scopes);
        remaining.remove(providerId);
        Map<String, String> unscored = new LinkedHashMap<>(unscoredConnections);
        unscored.remove(providerId);
        return new TranscriptionSettings(providerId.equals(activeProvider) ? null : activeProvider, next, verified, remaining,
            limits, liveLimits, prices, acknowledgements, hintTerms, limitsVersion, unscored);
    }

    public TranscriptionSettings withActiveProvider(@Nullable String providerId) {
        return new TranscriptionSettings(providerId, connections, verifications, scopes, limits, liveLimits, prices,
            acknowledgements, hintTerms, limitsVersion, unscoredConnections);
    }

    public TranscriptionSettings withLimits(TranscriptionUsageLimits nextLimits, LiveTranscriptionLimits nextLive,
                                            TranscriptionPrices nextPrices) {
        if (nextLimits.equals(effectiveLimits()) && nextLive.equals(effectiveLiveLimits()) && nextPrices.equals(effectivePrices())) {
            return this;
        }
        return new TranscriptionSettings(activeProvider, connections, verifications, scopes, nextLimits, nextLive, nextPrices,
            acknowledgements, hintTerms, limitsVersion + 1, unscoredConnections);
    }

    public TranscriptionSettings withAcknowledgements(ProcessingAcknowledgements next) {
        return new TranscriptionSettings(activeProvider, connections, verifications, scopes, limits, liveLimits, prices, next,
            hintTerms, limitsVersion, unscoredConnections);
    }

    public TranscriptionSettings withHintTerms(List<String> terms) {
        return new TranscriptionSettings(activeProvider, connections, verifications, scopes, limits, liveLimits, prices,
            acknowledgements, terms, limitsVersion, unscoredConnections);
    }

    public TranscriptionSettings withVerification(String providerId, EndpointVerification verification, boolean scored) {
        Map<String, EndpointVerification> next = new LinkedHashMap<>(verifications);
        next.put(providerId, verification);
        Map<String, String> unscored = new LinkedHashMap<>(unscoredConnections);
        if (scored) {
            unscored.remove(providerId);
        } else {
            unscored.put(providerId, verification.fingerprint());
        }
        return new TranscriptionSettings(activeProvider, connections, next, scopes, limits, liveLimits, prices, acknowledgements,
            hintTerms, limitsVersion, unscored);
    }

    public boolean unscored(TranscriptionConnection connection) {
        return connection.fingerprint().equals(unscoredConnections.get(connection.provider().id()));
    }

    public record StoredTranscriptionConnection(
        @Nullable String baseUrl,
        @Nullable String apiKey,
        @Nullable String model,
        List<String> languages
    ) implements StoredEndpoint {
        public static final StoredTranscriptionConnection EMPTY =
            new StoredTranscriptionConnection(null, null, null, List.of());

        public StoredTranscriptionConnection {
            languages = languages == null ? List.of() : List.copyOf(languages);
        }

        public StoredTranscriptionConnection withValues(@Nullable String url, @Nullable String key, @Nullable String chosenModel,
                                                        List<String> chosenLanguages) {
            return new StoredTranscriptionConnection(url, key, chosenModel, chosenLanguages);
        }

        @Override
        public String toString() {
            return "StoredTranscriptionConnection[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model="
                + model + ", languages=" + languages + "]";
        }
    }
}
