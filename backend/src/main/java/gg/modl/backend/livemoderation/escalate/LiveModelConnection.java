package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.connection.AiConnectionService;
import gg.modl.backend.ai.connection.AiProviderSettings;
import gg.modl.backend.ai.connection.AiSettingsStore;
import gg.modl.backend.ai.connection.AiTokenPrices;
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
            .map(model -> new AiConnection(connection.provider(), connection.baseUrl(), connection.apiKey(), model, connection.shape())));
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
        return ready().map(connection -> connection.provider().id() + "/" + connection.model()).orElse("");
    }
}
