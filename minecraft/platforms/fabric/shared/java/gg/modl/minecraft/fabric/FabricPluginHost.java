package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginHost;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.RconPorts;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.server.ServerProperties;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

final class FabricPluginHost implements PluginHost {
    private final FabricServer server;
    private final Path dataFolder;
    private final Path serverDirectory;
    private final PluginLogger logger;

    FabricPluginHost(FabricServer server, Path dataFolder, Path serverDirectory, PluginLogger logger) {
        this.server = server;
        this.dataFolder = dataFolder;
        this.serverDirectory = serverDirectory;
        this.logger = logger;
    }

    @Override
    public PlatformType platformType() {
        return PlatformType.FABRIC;
    }

    @Override
    public Path dataFolder() {
        return dataFolder;
    }

    @Override
    public PluginLogger logger() {
        return logger;
    }

    @Override
    public void runOnMainThread(Runnable task) {
        server.execute(task);
    }

    @Override
    public Optional<StartupFailure> unmetRequirement() {
        return Optional.empty();
    }

    @Override
    public Set<Integer> gamePorts() {
        return ServerProperties.in(serverDirectory).gamePorts();
    }

    @Override
    public Set<Integer> rconPorts() {
        return RconPorts.fromServerProperties(serverDirectory.resolve(RconPorts.SERVER_PROPERTIES));
    }
}
