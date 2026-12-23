package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.capability.EndpointVerification;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.capability.ScopeRecords;
import gg.modl.backend.ai.capability.StoredEndpoint;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record ScreeningSettings(
    @Nullable String activeProvider,
    Map<String, StoredScreeningConnection> connections,
    Map<String, EndpointVerification> verifications,
    Map<String, RecordedScope> scopes,
    @Nullable ScreenUsageLimits limits,
    long limitsVersion,
    @Nullable ProcessingAcknowledgements acknowledgements
) implements ScopeRecords<ScreeningSettings> {
    public static final ScreeningSettings EMPTY = new ScreeningSettings(null, Map.of(), Map.of(), Map.of(), null, 0L, null);

    public ScreeningSettings {
        connections = connections == null ? Map.of() : Map.copyOf(connections);
        verifications = verifications == null ? Map.of() : Map.copyOf(verifications);
        scopes = scopes == null ? Map.of() : Map.copyOf(scopes);
    }

    public Optional<StoredScreeningConnection> connection(String providerId) {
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
    public ScreeningSettings withScope(String providerId, RecordedScope scope) {
        Map<String, RecordedScope> next = new LinkedHashMap<>(scopes);
        next.put(providerId, scope);
        return new ScreeningSettings(activeProvider, connections, verifications, next, limits, limitsVersion, acknowledgements);
    }

    public ScreenUsageLimits effectiveLimits() {
        return limits != null && limits.withinBounds() ? limits : ScreenUsageLimits.DEFAULTS;
    }

    public ProcessingAcknowledgements effectiveAcknowledgements() {
        return acknowledgements == null ? ProcessingAcknowledgements.NONE : acknowledgements;
    }

    public ScreeningSettings withConnection(String providerId, StoredScreeningConnection connection) {
        Map<String, StoredScreeningConnection> next = new LinkedHashMap<>(connections);
        next.put(providerId, connection);
        return new ScreeningSettings(activeProvider, next, verifications, scopes, limits, limitsVersion, acknowledgements);
    }

    public ScreeningSettings withoutConnections() {
        return new ScreeningSettings(null, Map.of(), Map.of(), Map.of(), limits, limitsVersion, acknowledgements);
    }

    public ScreeningSettings withActiveProvider(@Nullable String providerId) {
        return new ScreeningSettings(providerId, connections, verifications, scopes, limits, limitsVersion, acknowledgements);
    }

    public ScreeningSettings withVerification(String providerId, EndpointVerification verification) {
        Map<String, EndpointVerification> next = new LinkedHashMap<>(verifications);
        next.put(providerId, verification);
        return new ScreeningSettings(activeProvider, connections, next, scopes, limits, limitsVersion, acknowledgements);
    }

    public ScreeningSettings withLimits(ScreenUsageLimits next) {
        return next.equals(effectiveLimits()) ? this
            : new ScreeningSettings(activeProvider, connections, verifications, scopes, next, limitsVersion + 1, acknowledgements);
    }

    public ScreeningSettings withAcknowledgements(ProcessingAcknowledgements next) {
        return new ScreeningSettings(activeProvider, connections, verifications, scopes, limits, limitsVersion, next);
    }

    public record StoredScreeningConnection(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model)
        implements StoredEndpoint {
        public static final StoredScreeningConnection EMPTY = new StoredScreeningConnection(null, null, null);

        @Override
        public String toString() {
            return "StoredScreeningConnection[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "none" : "set") + ", model=" + model
                + "]";
        }
    }
}
