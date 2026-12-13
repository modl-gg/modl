package gg.modl.minecraft.fabric;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.BackendServices;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.boot.CoreBootstrap;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginLifecycle;
import gg.modl.minecraft.core.boot.RunningNotice;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.connection.ConnectionConfig;
import gg.modl.minecraft.core.connection.ConnectionConfigException;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Slf4jPluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.member.FeaturesLifecycle;
import gg.modl.minecraft.features.member.MemberMode;
import gg.modl.minecraft.features.moderation.LocalModerationSink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import gg.modl.minecraft.features.statwipe.DirectStatWipeExecutor;
import gg.modl.minecraft.fabric.command.FabricCommands;
import gg.modl.minecraft.fabric.features.FabricFeaturesContext;
import gg.modl.minecraft.fabric.features.FabricFeaturesResources;
import gg.modl.minecraft.fabric.features.FabricServerCommands;
import gg.modl.minecraft.fabric.features.FabricServerFeatures;
import gg.modl.minecraft.fabric.login.FabricLogins;
import gg.modl.minecraft.fabric.login.LoginGate;
import gg.modl.minecraft.fabric.menu.FabricMenus;
import gg.modl.minecraft.fabric.player.FabricPlayerEvents;
import gg.modl.minecraft.fabric.player.ProxyVerdictGuard;
import gg.modl.minecraft.fabric.server.ServerProperties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Map;

final class FabricModl {
    private static final String LOGGER_NAME = "modl";
    private static final String PLATFORM_NAME = "Fabric";

    private final PluginLogger logger = new Slf4jPluginLogger(LoggerFactory.getLogger(LOGGER_NAME));
    private final Path serverDirectory = FabricLoader.getInstance().getGameDir();
    private final Path dataFolder = FabricLoader.getInstance().getConfigDir().resolve(LOGGER_NAME);
    private final FabricServer server = new FabricServer(logger);
    private final FabricCommands commands = new FabricCommands(server, logger);
    private final FabricServerCommands serverCommands = new FabricServerCommands();
    private final FabricMenus menus = FabricMenus.detect(server, logger);
    private final LoadedDriverLibraries driverLibraries = new LoadedDriverLibraries();
    private final ProxyForwarding forwarding = FabricMods.isLoaded(FabricMods.FABRIC_PROXY_LITE)
            ? ProxyForwarding.FABRIC_PROXY_LITE : ProxyForwarding.NONE;
    private final PluginLifecycle lifecycle =
            new PluginLifecycle(new FabricPluginHost(server, dataFolder, serverDirectory, logger), forwarding);
    private final CoreBootstrap core = CoreBootstrap.of(this::prepareCore, this::connectCore, this::stopCore);
    private @Nullable PreparedCore preparedCore;
    private @Nullable MemberMode memberMode;

    void initialize() {
        FabricEvents.register(this, server, commands, serverCommands, menus);
        FabricLogins.install(new LoginGate<>(lifecycle.entrance(), logger, System::nanoTime));
        lifecycle.load(this::loadLibraries);
        ConnectionConfig config = lifecycle.config();
        if (config != null && config.getMode().isMember()) return;
        lifecycle.enable(startupRequest(), core);
    }

    void serverStarted(MinecraftServer started) {
        server.attach(started);
        menus.start();
        ConnectionConfig config = lifecycle.config();
        if (config != null && config.getMode().isMember()) enableMemberMode(config);
    }

    void serverStopping() {
        lifecycle.shutdown();
        stopMemberMode();
        menus.close();
        server.detach();
    }

    void serverTick() {
        server.tick();
        FabricServerFeatures.tick();
    }

    private void loadLibraries() {
        RuntimeLibraryLoader libraries = new RuntimeLibraryLoader(new DownloadOnlyLibraryManager(logger, dataFolder),
                PlatformType.FABRIC, getClass().getClassLoader());
        libraries.loadAll();
        driverLibraries.loaded(libraries);
    }

    private StartupRequest startupRequest() {
        return new StartupRequest(PluginInfo.VERSION, PlatformType.FABRIC.name(), serverVersion(),
                ServerProperties.in(serverDirectory).maxPlayers());
    }

    private static String serverVersion() {
        return "Fabric Loader " + FabricMods.versionOf(FabricMods.LOADER) + " (MC: " + FabricMods.versionOf(FabricMods.MINECRAFT) + ")";
    }

    private void prepareCore(CoreAvailability availability) {
        CoreConfigBootstrap.updateRuntimeConfigs(dataFolder, logger);
        Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(dataFolder).root();
        ServerFeaturesConfig featuresConfig = AbstractServerFeatures.loadConfig(new FabricFeaturesResources(dataFolder), logger);
        FabricPlatform platform = new FabricPlatform(server, commands, menus, logger, dataFolder.toFile(),
                PluginConfiguration.configuredServerName(dataFolder, logger), serverVersion(),
                ServerProperties.in(serverDirectory).maxPlayers(), forwarding);
        PluginLoader loader = PluginLoader.create(platform, dataFolder, new ChatMessageCache(), availability,
                driverLibraries, YamlValues.nestedBool(configuration, "debug", false),
                YamlValues.nestedBool(configuration, "server.query_mojang", false));
        preparedCore = new PreparedCore(loader, platform, featuresConfig);
    }

    private LoginCheck connectCore(BackendSession session) {
        PreparedCore prepared = preparedCore;
        if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
        BackendServices backend = prepared.loader.connect(session, services -> enableCoreServices(prepared, services));
        logger.info(RunningNotice.of(PLATFORM_NAME));
        return backend.getLoginCheck();
    }

    private void stopCore() {
        PreparedCore prepared = preparedCore;
        preparedCore = null;
        if (prepared != null) prepared.loader.shutdown();
    }

    private void enableCoreServices(PreparedCore prepared, BackendServices backend) {
        PluginLoader loader = prepared.loader;
        FabricPlatform platform = prepared.platform;
        HttpClientHolder httpClientHolder = loader.getHttpClientHolder();
        FabricServerFeatures features = new FabricServerFeatures(new FabricFeaturesContext(server, dataFolder, logger),
                prepared.featuresConfig, logger, serverCommands);
        backend.onShutdown("disable the server features", features::disable);
        features.enableStandalone(BackendTicketCreator.standalone(logger, httpClientHolder::getClient),
                loader.getLocalMemberActionSender(), platform::getServerName, loader.getLocaleManager());
        LocalModerationSink moderationSink = LocalModerationSink.attach(features.getModerationReconciler(),
                loader.getModerationPublisher());
        backend.onShutdown("stop feeding the moderation state to the server features", moderationSink::detach);
        backend.getFeatureSettings().bind(features);
        backend.onShutdown("stop applying the panel's feature settings", backend.getFeatureSettings()::unbind);
        backend.getSyncService().setStatWipeExecutor(new DirectStatWipeExecutor(features, platform.getServerName(), logger));
        Runnable stopPlayerEvents = FabricPlayerEvents.activate(backend.getPlayerSessionService(), loader.getChatService(),
                loader.getCommandInterceptService(), loader.getChatCommandLogService(), platform::getServerName, logger);
        backend.onShutdown("stop handling player events", stopPlayerEvents);
    }

    private void enableMemberMode(ConnectionConfig config) {
        try {
            ServerFeaturesConfig featuresConfig = AbstractServerFeatures.loadConfig(new FabricFeaturesResources(dataFolder), logger);
            Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(dataFolder).root();
            ProxyVerdictGuard.activate(forwarding);
            memberMode = MemberMode.<FabricServerFeatures>starting()
                    .features(new FabricServerFeatures(new FabricFeaturesContext(server, dataFolder, logger), featuresConfig,
                            logger, serverCommands))
                    .platformType(PlatformType.FABRIC)
                    .config(config)
                    .configPath(lifecycle.configPath())
                    .request(startupRequest())
                    .logger(logger)
                    .debug(YamlValues.nestedBool(configuration, "debug", false))
                    .lifecycle(FeaturesLifecycle.<FabricServerFeatures>none())
                    .reloadedRemoteSettings(() -> lifecycle.reloadConnectionConfig().getRemote())
                    .enable();
            logger.info(RunningNotice.behindProxy(PLATFORM_NAME));
        } catch (ConnectionConfigException invalid) {
            logger.severe(invalid.getMessage());
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl failed to start in behind-proxy mode", failure);
        }
    }

    private void stopMemberMode() {
        ProxyVerdictGuard.deactivate();
        MemberMode running = memberMode;
        memberMode = null;
        if (running != null) running.disable();
    }

    private static final class PreparedCore {
        private final PluginLoader loader;
        private final FabricPlatform platform;
        private final ServerFeaturesConfig featuresConfig;

        private PreparedCore(PluginLoader loader, FabricPlatform platform, ServerFeaturesConfig featuresConfig) {
            this.loader = loader;
            this.platform = platform;
            this.featuresConfig = featuresConfig;
        }
    }
}
