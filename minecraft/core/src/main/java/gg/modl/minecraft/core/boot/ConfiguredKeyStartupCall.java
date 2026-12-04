package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.connection.BackendConnections;

import java.io.IOException;
import java.util.Optional;

final class ConfiguredKeyStartupCall implements StartupCall {
    private final BackendSource source;
    private final BackendConnections connections;
    private final StartupCall call;

    ConfiguredKeyStartupCall(BackendSource source, BackendConnections connections, StartupCall call) {
        this.source = source;
        this.connections = connections;
        this.call = call;
    }

    @Override
    public String serverUrl() {
        return call.serverUrl();
    }

    @Override
    public StartupResponse call() throws IOException {
        Optional<String> configured = source.configuredApiKey();
        if (configured.isPresent()) connections.useApiKey(configured.get());
        return call.call();
    }
}
