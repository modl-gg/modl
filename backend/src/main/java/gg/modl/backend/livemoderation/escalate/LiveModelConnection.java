package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.capability.CapabilityDigest;
import gg.modl.backend.ai.connection.AiConnectionService;
import gg.modl.backend.ai.connection.AiProviderSettings;
import gg.modl.backend.ai.connection.AiSettingsStore;
import gg.modl.backend.ai.connection.AiTokenPrices;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnection;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class LiveModelConnection {
    private final AiConnectionService connections;
    private final AiSettingsStore store;

    public LiveModelConnection(AiConnectionService connections, AiSettingsStore store) {
        this.connections = connections;
        this.store = store;
    }

    public Optional<AiConnection> ready() {
        return connections.state().ready().flatMap(connection -> store.current().connection(connection.provider().id())
            .map(AiProviderSettings.StoredConnection::liveModel)
            .filter(model -> !model.isBlank())
            .map(model -> new AiConnection(connection.provider(), connection.baseUrl(), connection.apiKey(), model,
                model.equals(connection.model()) ? connection.shape() : null)));
    }

    public boolean sendsToPublicProvider() {
        return ready().filter(connection -> !recordedAsLocal(connection)).isPresent();
    }

    private boolean recordedAsLocal(AiConnection connection) {
        return store.current().scope(connection.provider().id())
            .flatMap(recorded -> recorded.forUrl(connection.baseUrl()))
            .filter(scope -> scope == AiResolvedScope.LOCAL)
            .isPresent();
    }

    public int maxOutputTokens() {
        return connections.state().limits().maxOutputTokens();
    }

    public Optional<AiTokenPrices> prices() {
        return connections.state().ready().flatMap(connection -> store.current().connection(connection.provider().id()))
            .filter(LiveModelConnection::hasLiveModel)
            .map(AiProviderSettings.StoredConnection::livePrices);
    }

    private static boolean hasLiveModel(AiProviderSettings.StoredConnection stored) {
        String model = stored.liveModel();
        return model != null && !model.isBlank();
    }

    public String fingerprint() {
        return ready()
            .map(connection -> CapabilityDigest.of(connection.provider().id(), connection.baseUrl().toString(),
                connection.chosenModel().orElse("")))
            .orElse("");
    }
}
