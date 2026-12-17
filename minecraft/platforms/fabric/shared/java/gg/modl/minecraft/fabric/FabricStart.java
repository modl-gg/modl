package gg.modl.minecraft.fabric;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginLifecycle;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.login.EntranceGate;
import gg.modl.minecraft.fabric.login.FabricLogins;
import gg.modl.minecraft.fabric.login.LoginGate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

final class FabricStart {
    private static final String DATA_FOLDER = "modl";
    private static final String FABRIC_PROXY_LITE_NAME = "FabricProxy-Lite";

    private final PluginLogger logger = FabricConsole.LOGGER;
    private final Path serverDirectory = FabricLoader.getInstance().getGameDir();
    private final Path dataFolder = FabricLoader.getInstance().getConfigDir().resolve(DATA_FOLDER);
    private final FabricServer server = new FabricServer(logger);
    private final LoadedDriverLibraries driverLibraries = new LoadedDriverLibraries();
    private final DetectedForwarding forwarding = FabricMods.isLoaded(FabricMods.FABRIC_PROXY_LITE)
            ? DetectedForwarding.byMod(ProxyForwarding.FABRIC_PROXY_LITE, FABRIC_PROXY_LITE_NAME)
            : DetectedForwarding.none();
    private final PluginLifecycle lifecycle =
            new PluginLifecycle(new FabricPluginHost(server, dataFolder, serverDirectory, logger), forwarding);

    void shutDownWithServer() {
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> lifecycle.shutdown());
    }

    @Nullable ConnectionConfig load() {
        return lifecycle.load(() -> driverLibraries.loaded(FabricRuntimeLibraries.load(logger, dataFolder)));
    }

    void checkLoginsThroughLifecycle() {
        FabricLogins.install(new EntranceGate<>(lifecycle.entrance(), logger, System::nanoTime));
    }

    void admitLoginsAsMember() {
        FabricLogins.install(LoginGate.admitting());
    }

    StartupRequest startupRequest() {
        return new StartupRequest(PluginInfo.VERSION, PlatformType.FABRIC.name(), serverVersion(),
                ServerPropertiesFile.in(serverDirectory).maxPlayers());
    }

    static String serverVersion() {
        return "Fabric Loader " + FabricMods.versionOf(FabricModIds.LOADER) + " (MC: " + FabricMods.versionOf(FabricModIds.MINECRAFT) + ")";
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
        return forwarding.kind();
    }

    PluginLifecycle lifecycle() {
        return lifecycle;
    }
}
