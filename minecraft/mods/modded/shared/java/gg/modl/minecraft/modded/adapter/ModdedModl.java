package gg.modl.minecraft.modded.adapter;

import com.mojang.brigadier.CommandDispatcher;
import gg.modl.minecraft.core.BackendServices;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.boot.CoreBootstrap;
import gg.modl.minecraft.core.boot.RunningNotice;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.config.yaml.CoreConfigBootstrap;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.util.YamlValues;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.member.FeaturesLifecycle;
import gg.modl.minecraft.features.member.MemberMode;
import gg.modl.minecraft.features.moderation.LocalModerationSink;
import gg.modl.minecraft.features.reporter.BackendTicketCreator;
import gg.modl.minecraft.features.statwipe.DirectStatWipeExecutor;
import gg.modl.minecraft.modded.adapter.command.ModdedCommands;
import gg.modl.minecraft.modded.adapter.features.ModdedFeaturesContext;
import gg.modl.minecraft.modded.adapter.features.ModdedServerCommands;
import gg.modl.minecraft.modded.adapter.features.ModdedServerFeatures;
import gg.modl.minecraft.modded.adapter.menu.ModdedMenus;
import gg.modl.minecraft.modded.adapter.player.ModdedPlayerEvents;
import gg.modl.minecraft.modded.adapter.player.PlayerDepartures;
import gg.modl.minecraft.modded.adapter.player.PlayerHooks;
import gg.modl.minecraft.modded.adapter.player.ProxyVerdictGuard;
import gg.modl.minecraft.modded.features.ModdedFeaturesResources;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Map;

final class ModdedModl implements ServerEvents {
    private final ModdedStart start;
    private final ModdedCommands commands;
    private final ModdedServerCommands serverCommands = new ModdedServerCommands();
    private final ModdedMenus menus;
    private final @Nullable ConnectionConfig memberConfig;
    private @Nullable PreparedCore preparedCore;
    private @Nullable MemberMode memberMode;

    private ModdedModl(ModdedStart start, @Nullable ConnectionConfig memberConfig) {
        this.start = start;
        this.memberConfig = memberConfig;
        this.commands = new ModdedCommands(start.server(), start.logger());
        this.menus = new ModdedMenus(start.loader(), start.server(), start.logger());
    }

    static void member(ModdedStart start, ConnectionConfig config) {
        registered(start, config);
    }

    private static ModdedModl registered(ModdedStart start, @Nullable ConnectionConfig memberConfig) {
        ModdedModl modl = new ModdedModl(start, memberConfig);
        start.loader().listen(modl);
        PlayerDepartures.listen(modl::playerLeft);
        return modl;
    }

    static CoreBootstrap core(ModdedStart start) {
        return new Core(start);
    }

    @Override
    public void serverStarted(MinecraftServer started) {
        start.server().attach(started);
        menus.start();
        ConnectionConfig member = memberConfig;
        if (member != null) enableMemberMode(member);
    }

    @Override
    public void serverStopping() {
        stopMemberMode();
        menus.close();
        start.server().detach();
    }

    @Override
    public void serverTick() {
        start.server().tick();
        ModdedServerFeatures.tick();
    }

    @Override
    public void playerJoined(ServerPlayer player) {
        start.server().joined(player);
        PlayerHooks.joined(player);
    }

    private void playerLeft(ServerPlayer player) {
        PlayerHooks.left(player);
        menus.left(player.getUUID());
        start.server().left(player);
    }

    @Override
    public void commandsRegistered(CommandDispatcher<CommandSourceStack> dispatcher) {
        commands.dispatcherBuilt(dispatcher);
        serverCommands.register(dispatcher);
    }

    private void prepareCore(CoreAvailability availability) {
        CoreConfigBootstrap.updateRuntimeConfigs(start.dataFolder(), start.logger());
        Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(start.dataFolder()).root();
        ServerFeaturesConfig featuresConfig = loadFeaturesConfig();
        ModdedPlatform platform = new ModdedPlatform(start.server(), commands, menus, start.logger(), start.dataFolder().toFile(),
                PluginConfiguration.configuredServerName(start.dataFolder(), start.logger()), start.loader(),
                ServerPropertiesFile.in(start.serverDirectory()).maxPlayers(), start.forwarding());
        PluginLoader loader = PluginLoader.create(platform, start.dataFolder(), new ChatMessageCache(), availability,
                start.driverLibraries(), YamlValues.nestedBool(configuration, "debug", false),
                YamlValues.nestedBool(configuration, "server.query_mojang", false));
        preparedCore = new PreparedCore(loader, platform, featuresConfig);
    }

    private LoginCheck connectCore(BackendSession session) {
        PreparedCore prepared = preparedCore;
        if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
        BackendServices backend = prepared.loader.connect(session, services -> enableCoreServices(prepared, session, services));
        start.logger().info(RunningNotice.of(start.loader().displayName()));
        return backend.getLoginCheck();
    }

    private void stopCore() {
        PreparedCore prepared = preparedCore;
        preparedCore = null;
        if (prepared != null) prepared.loader.shutdown();
    }

    private void enableCoreServices(PreparedCore prepared, BackendSession session, BackendServices backend) {
        PluginLoader loader = prepared.loader;
        ModdedPlatform platform = prepared.platform;
        HttpClientHolder httpClientHolder = loader.getHttpClientHolder();
        ModdedServerFeatures features = serverFeatures(prepared.featuresConfig);
        backend.onShutdown("disable the server features", features::disable);
        features.enableStandalone(BackendTicketCreator.standalone(start.logger(), httpClientHolder::getClient),
                loader.getLocalMemberActionSender(), platform::getServerName, loader.getLocaleManager(),
                loader.getVoiceMuteRoster(), loader.getPanelUrl()::known, httpClientHolder::getClient);
        features.uploadEvidenceTo(session.getConnections());
        PluginServices services = PluginServices.get();
        services.setVoiceCaptureService(features.voiceCaptureService());
        backend.onShutdown("forget the voice capture service", () -> services.setVoiceCaptureService(null));
        backend.answerVoiceCapturesWith(features.hostedVoiceCaptures());
        LocalModerationSink moderationSink = LocalModerationSink.attach(features.getModerationReconciler(),
                loader.getModerationPublisher());
        backend.onShutdown("stop feeding the moderation state to the server features", moderationSink::detach);
        backend.getFeatureSettings().bind(features);
        backend.onShutdown("stop applying the panel's feature settings", backend.getFeatureSettings()::unbind);
        backend.getSyncService().setStatWipeExecutor(new DirectStatWipeExecutor(features, platform.getServerName(), start.logger()));
        Runnable stopPlayerEvents = ModdedPlayerEvents.activate(backend.getPlayerSessionService(), loader.getChatService(),
                loader.getCommandInterceptService(), loader.getChatCommandLogService(), platform::getServerName, start.logger(),
                start.server()::player);
        backend.onShutdown("stop handling player events", stopPlayerEvents);
    }

    private void enableMemberMode(ConnectionConfig config) {
        try {
            ServerFeaturesConfig featuresConfig = loadFeaturesConfig();
            Map<String, Object> configuration = RuntimeConfigSource.readOrEmpty(start.dataFolder()).root();
            ProxyVerdictGuard.activate(start.forwarding());
            memberMode = MemberMode.<ModdedServerFeatures>starting()
                    .features(serverFeatures(featuresConfig))
                    .platformType(start.loader().platformType())
                    .config(config)
                    .configPath(start.lifecycle().configPath())
                    .selfUpdate(start.lifecycle().selfUpdate())
                    .request(start.startupRequest())
                    .logger(start.logger())
                    .debug(YamlValues.nestedBool(configuration, "debug", false))
                    .lifecycle(FeaturesLifecycle.<ModdedServerFeatures>none())
                    .reloadedRemoteSettings(() -> start.lifecycle().reloadConnectionConfig().getRemote())
                    .apiKeyOnDisk(start.lifecycle()::configuredRemoteApiKey)
                    .enable();
            start.logger().info(RunningNotice.behindProxy(start.loader().displayName()));
        } catch (ConnectionConfigException invalid) {
            start.logger().severe(invalid.getMessage());
            start.lifecycle().selfUpdate().startFailed(MemberMode.failedToStart(invalid));
        } catch (RuntimeException | LinkageError failure) {
            start.logger().warning("modl failed to start in behind-proxy mode", failure);
            start.lifecycle().selfUpdate().startFailed(MemberMode.failedToStart(failure));
        }
    }

    private ServerFeaturesConfig loadFeaturesConfig() {
        return AbstractServerFeatures.loadConfig(new ModdedFeaturesResources(start.dataFolder()), start.logger());
    }

    private ModdedServerFeatures serverFeatures(ServerFeaturesConfig featuresConfig) {
        ModdedFeaturesContext context = new ModdedFeaturesContext(start.server(), start.dataFolder(), start.logger(),
                start.loader().minecraftVersion());
        return new ModdedServerFeatures(context, featuresConfig, start.logger(), serverCommands, commands::namesOf,
                start.loader().hasPacketEvents(), start.loader());
    }

    private void stopMemberMode() {
        ProxyVerdictGuard.deactivate();
        MemberMode running = memberMode;
        memberMode = null;
        if (running != null) running.disable();
    }

    private static final class PreparedCore {
        private final PluginLoader loader;
        private final ModdedPlatform platform;
        private final ServerFeaturesConfig featuresConfig;

        private PreparedCore(PluginLoader loader, ModdedPlatform platform, ServerFeaturesConfig featuresConfig) {
            this.loader = loader;
            this.platform = platform;
            this.featuresConfig = featuresConfig;
        }
    }

    private static final class Core implements CoreBootstrap {
        private final ModdedStart start;
        private @Nullable ModdedModl modl;

        private Core(ModdedStart start) {
            this.start = start;
        }

        @Override
        public void prepare(CoreAvailability availability) {
            ModdedModl prepared = registered(start, null);
            modl = prepared;
            prepared.prepareCore(availability);
        }

        @Override
        public LoginCheck connect(BackendSession session) {
            ModdedModl prepared = modl;
            if (prepared == null) throw new IllegalStateException("the core connected before it was prepared");
            return prepared.connectCore(session);
        }

        @Override
        public void stop() {
            ModdedModl prepared = modl;
            if (prepared != null) prepared.stopCore();
        }
    }
}
