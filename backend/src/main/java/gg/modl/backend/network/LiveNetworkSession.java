package gg.modl.backend.network;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;

public record LiveNetworkSession(
    String instanceId,
    String name,
    ServerRole role,
    MinecraftCredential credential,
    String pluginVersion,
    int onlinePlayers,
    Instant connectedAt,
    List<ProxyServer> proxyServers,
    @Nullable FeatureStatus features,
    @Nullable PluginUpdateReport update
) {
    public @Nullable String keyName() {
        return credential.keyName();
    }
}
