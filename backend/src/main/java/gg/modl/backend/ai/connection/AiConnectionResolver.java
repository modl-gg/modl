package gg.modl.backend.ai.connection;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityEndpoint;
import gg.modl.backend.ai.capability.CapabilityEndpoints;
import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.EndpointResolution;
import gg.modl.backend.ai.connection.AiProviderSettings.StoredConnection;
import gg.modl.backend.ai.http.AiBaseUrlPolicy;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class AiConnectionResolver {
    private final CapabilityEndpoints<AiProviderDefinition> endpoints;

    public AiConnectionResolver(CapabilityEnvironment environment, AiProviderCatalog catalog, AiBaseUrlPolicy baseUrlPolicy) {
        this.endpoints = new CapabilityEndpoints<>(AiCapability.CHAT, environment, catalog, baseUrlPolicy);
    }

    public CapabilityEndpoints<AiProviderDefinition> endpoints() {
        return endpoints;
    }

    public AiConnectionState resolve(AiProviderSettings stored) {
        return state(endpoints.resolve(stored.activeProvider(), stored::connection), stored);
    }

    public AiConnectionState effective(AiProviderDefinition provider, AiProviderSettings stored) {
        return state(endpoints.effective(provider, stored.connection(provider.id())), stored);
    }

    public static AiConnection connectionOf(CapabilityEndpoint<AiProviderDefinition> endpoint) {
        return new AiConnection(endpoint.provider(), endpoint.baseUrl(), endpoint.apiKey(), endpoint.model(), null);
    }

    private static AiConnectionState state(EndpointResolution<AiProviderDefinition> resolution, AiProviderSettings stored) {
        Optional<AiConnection> connection = resolution.endpoint().map(endpoint -> {
            AiConnection resolved = connectionOf(endpoint);
            return resolved.withShape(shapeFor(stored.connection(endpoint.provider().id()).orElse(StoredConnection.EMPTY), resolved));
        });
        return new AiConnectionState(resolution.readiness(), resolution.provider(), connection, resolution.managed(),
            stored.effectiveLimits());
    }

    @Nullable
    private static AiRequestShape shapeFor(StoredConnection saved, AiConnection connection) {
        if (saved.requestShape() == null || !connection.fingerprint().equals(saved.shapeFingerprint())) {
            return null;
        }
        return saved.requestShape().toShape().orElse(null);
    }
}
