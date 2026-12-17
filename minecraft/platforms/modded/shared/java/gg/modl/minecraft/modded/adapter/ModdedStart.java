package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.PluginLifecycle;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.MixinTargets;
import gg.modl.minecraft.modded.ModdedConsole;
import gg.modl.minecraft.modded.adapter.login.ModdedLogins;
import gg.modl.minecraft.modded.login.EntranceGate;
import gg.modl.minecraft.modded.login.LoginGate;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

public final class ModdedStart {
    private static final String DATA_FOLDER = "modl";

    private final ModdedLoader loader;
    private final PluginLogger logger = ModdedConsole.LOGGER;
    private final Path serverDirectory;
    private final Path dataFolder;
    private final ModdedServer server = new ModdedServer(logger);
    private final LoadedDriverLibraries driverLibraries = new LoadedDriverLibraries();
    private final ProxyForwarding forwarding;
    private final PluginLifecycle lifecycle;

    private ModdedStart(ModdedLoader loader) {
        this.loader = loader;
        this.serverDirectory = loader.serverDirectory();
        this.dataFolder = loader.configDirectory().resolve(DATA_FOLDER);
        this.forwarding = loader.forwarding().kind();
        this.lifecycle = new PluginLifecycle(new ModdedPluginHost(loader.platformType(), server, dataFolder, serverDirectory, logger),
                loader.forwarding());
    }

    public static void run(ModdedLoader loader) {
        MixinTargets.loadAll(ModdedStart.class.getClassLoader());
        ModdedStart start = new ModdedStart(loader);
        loader.onServerStopping(start.lifecycle::shutdown);
        ModdedLogins.install(new EntranceGate<>(start.lifecycle.entrance(), start.logger, System::nanoTime));
        ConnectionConfig config = start.load();
        if (config != null && config.getMode().isMember()) {
            ModdedLogins.install(LoginGate.admitting());
            ModdedModl.member(start, config);
            return;
        }
        start.lifecycle.enable(start.startupRequest(), ModdedModl.core(start));
    }

    private @Nullable ConnectionConfig load() {
        return lifecycle.load(() -> driverLibraries.loaded(loader.loadLibraries(logger, dataFolder)));
    }

    StartupRequest startupRequest() {
        return new StartupRequest(PluginInfo.VERSION, loader.platformType().name(), loader.serverVersion(),
                ServerPropertiesFile.in(serverDirectory).maxPlayers());
    }

    ModdedLoader loader() {
        return loader;
    }

    PluginLogger logger() {
        return logger;
    }

    Path serverDirectory() {
        return serverDirectory;
    }

    Path dataFolder() {
        return dataFolder;
    }

    ModdedServer server() {
        return server;
    }

    LoadedDriverLibraries driverLibraries() {
        return driverLibraries;
    }

    ProxyForwarding forwarding() {
        return forwarding;
    }

    PluginLifecycle lifecycle() {
        return lifecycle;
    }
}
