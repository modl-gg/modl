package gg.modl.minecraft.fabric;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginLifecycle;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.login.FabricLogins;
import gg.modl.minecraft.fabric.login.LoginGate;
import gg.modl.minecraft.fabric.server.ServerProperties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

final class FabricStart {
    private static final String DATA_FOLDER = "modl";

    private final PluginLogger logger = FabricConsoleLogger.CONSOLE;
    private final Path serverDirectory = FabricLoader.getInstance().getGameDir();
    private final Path dataFolder = FabricLoader.getInstance().getConfigDir().resolve(DATA_FOLDER);
    private final FabricServer server = new FabricServer(logger);
    private final LoadedDriverLibraries driverLibraries = new LoadedDriverLibraries();
    private final ProxyForwarding forwarding = FabricMods.isLoaded(FabricMods.FABRIC_PROXY_LITE)
            ? ProxyForwarding.FABRIC_PROXY_LITE : ProxyForwarding.NONE;
    private final PluginLifecycle lifecycle =
            new PluginLifecycle(new FabricPluginHost(server, dataFolder, serverDirectory, logger), forwarding);

    void shutDownWithServer() {
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> lifecycle.shutdown());
    }

    boolean loadLibraries() {
        lifecycle.load(() -> driverLibraries.loaded(FabricRuntimeLibraries.load(logger, dataFolder)));
        return lifecycle.prerequisitesMet();
    }

    void failClosed() {
        installLoginGate();
        lifecycle.failClosedOnLoadFailure();
    }

    void installLoginGate() {
        FabricLogins.install(new LoginGate<>(lifecycle.entrance(), logger, System::nanoTime));
    }

    StartupRequest startupRequest() {
        return new StartupRequest(PluginInfo.VERSION, PlatformType.FABRIC.name(), serverVersion(),
                ServerProperties.in(serverDirectory).maxPlayers());
    }

    static String serverVersion() {
        return "Fabric Loader " + FabricMods.versionOf(FabricMods.LOADER) + " (MC: " + FabricMods.versionOf(FabricMods.MINECRAFT) + ")";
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

    FabricServer server() {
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
