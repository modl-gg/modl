package gg.modl.backend.ai.connection;

import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.model.AiConnection;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class SharedAiConnection {
    private final AiConnectionService connections;
    private final AiSettingsStore store;

    public SharedAiConnection(AiConnectionService connections, AiSettingsStore store) {
        this.connections = connections;
        this.store = store;
    }

    public Optional<AiConnection> ready() {
        return connections.state().ready();
    }

    public Optional<RecordedScope> recordedScope() {
        return ready().flatMap(connection -> store.current().scope(connection.provider().id())
            .filter(recorded -> recorded.forUrl(connection.baseUrl()).isPresent()));
    }
}
