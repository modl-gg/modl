package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginHost;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

final class ModdedPluginHost implements PluginHost {
    private final PlatformType platformType;
    private final ModdedServer server;
    private final Path dataFolder;
    private final Path serverDirectory;
    private final PluginLogger logger;

    ModdedPluginHost(PlatformType platformType, ModdedServer server, Path dataFolder, Path serverDirectory, PluginLogger logger) {
        this.platformType = platformType;
        this.server = server;
        this.dataFolder = dataFolder;
        this.serverDirectory = serverDirectory;
        this.logger = logger;
    }

    @Override
    public PlatformType platformType() {
        return platformType;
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
        return ServerPropertiesFile.in(serverDirectory).gamePorts();
    }

    @Override
    public Set<Integer> rconPorts() {
        return ServerPropertiesFile.in(serverDirectory).rconPorts();
    }
}
