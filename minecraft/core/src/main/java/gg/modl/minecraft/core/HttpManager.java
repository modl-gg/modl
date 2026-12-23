package gg.modl.minecraft.core;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.chat.live.LiveModerationClient;
import gg.modl.minecraft.core.impl.http.ModlHttpClientV3Impl;
import lombok.Getter;

@Getter
public class HttpManager {
    private final ModlHttpClient httpClient;
    private final LiveModerationClient liveModerationClient;
    private final BackendConnections connections;
    private final String apiUrl;
    private final boolean debugHttp;

    public HttpManager(BackendConnections connections, boolean debugHttp) {
        this.connections = connections;
        this.debugHttp = debugHttp;
        this.apiUrl = connections.resolve(ModlHttpClientV3Impl.BASE_PATH);
        ModlHttpClientV3Impl client = new ModlHttpClientV3Impl(connections, debugHttp);
        this.httpClient = client;
        this.liveModerationClient = client;
    }

    public void shutdown() {
        httpClient.shutdown();
    }
}
