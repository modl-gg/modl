package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.BackendEndpointResolver;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public interface BackendSource {
    void start(BackendAvailability availability);

    CompletableFuture<BackendEndpoint> endpoint();

    @Nullable String currentPanelUrl();

    String rejectedCredentialsRemedy();

    Optional<String> configuredApiKey();

    void shutdown();

    default HostedPanel hostedPanel() {
        return HostedPanel.NONE;
    }

    static BackendSource forConfig(ConnectionConfig config, Path dataFolder, String configPath, PluginLogger logger,
                                   Supplier<Optional<String>> apiKeyOnDisk) {
        switch (config.getMode()) {
            case EMBEDDED:
                return EmbeddedBackendSource.forPlugin(config.getEmbedded(), dataFolder, configPath, logger);
            case REMOTE:
                return new RemoteBackendSource(config.getRemote(), BackendEndpointResolver.fromEnvironment(), configPath,
                        logger, apiKeyOnDisk);
            default:
                throw new IllegalArgumentException("mode " + config.getMode().yamlName() + " does not connect to a modl server");
        }
    }
}
