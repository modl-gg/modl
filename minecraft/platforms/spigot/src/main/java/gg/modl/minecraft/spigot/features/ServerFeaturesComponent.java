package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.features.moderation.FeatureModerationOps;
import gg.modl.minecraft.features.moderation.LocalModerationOps;
import gg.modl.minecraft.features.reporter.ModlBackendReplayUploader;
import gg.modl.minecraft.features.reporter.hook.AnticheatIntegration;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.minecraft.features.voice.VoicePlatform;
import gg.modl.minecraft.spigot.voice.SpigotVoice;
import gg.modl.minecraft.spigot.command.CommandBlockExecutors;
import gg.modl.minecraft.spigot.command.SignCommands;
import gg.modl.minecraft.spigot.command.SpigotCommandOrigins;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.spigot.SpigotCommandNames;
import gg.modl.minecraft.spigot.features.command.ModlServerCommand;
import gg.modl.minecraft.spigot.features.command.ProxyCmdCommand;
import gg.modl.minecraft.spigot.features.handler.FreezeHandler;
import gg.modl.minecraft.spigot.features.handler.MemberChatGuard;
import gg.modl.minecraft.spigot.features.handler.StaffModeHandler;
import gg.modl.minecraft.spigot.features.reporter.hook.GrimHook;
import gg.modl.minecraft.spigot.features.reporter.hook.IntaveHook;
import gg.modl.minecraft.spigot.features.reporter.hook.PluginAnticheat;
import gg.modl.minecraft.spigot.features.reporter.hook.PolarHook;
import gg.modl.minecraft.spigot.features.reporter.hook.VulcanHook;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class ServerFeaturesComponent extends AbstractServerFeatures implements Listener {
    private final JavaPlugin plugin;
    private @Nullable StaffModeHandler staffModeHandler;
    private @Nullable FreezeHandler freezeHandler;
    private @Nullable MemberChatGuard memberChatGuard;
    private final List<PluginCommand> configuredCommands = new ArrayList<>();
    private final SpigotCommandOrigins commandOrigins;

    private static final String PACKET_EVENTS_MISSING =
            "[replay] PacketEvents is not installed or not initialized, so this server records no replays";
    private static final long UPLOAD_SHUTDOWN_GRACE_SECONDS = 5L;

    private final LocalReplayFiles replayFiles;
    private final SpigotCommandNames commandNames;
    private final SpigotChat chat;
    private volatile @Nullable SpigotReplays recorder;
    private volatile @Nullable FeatureTask cleanupTask;
    private final Set<SpigotReplays> stoppingRecorders = ConcurrentHashMap.newKeySet();
    private boolean packetEventsMissingNoticed;
    private volatile @Nullable ModlBackendReplayUploader replayUploader;

    public ServerFeaturesComponent(JavaPlugin plugin, ServerFeaturesConfig featuresConfig, PluginLogger logger,
                                   AnticheatRegistry anticheats, SpigotChat chat, SignCommands signCommands) {
        super(new SpigotFeaturesContext(plugin), featuresConfig, logger, anticheats);
        this.plugin = plugin;
        this.chat = chat;
        this.commandOrigins = new SpigotCommandOrigins(CommandBlockExecutors.withoutExecuteAs(), signCommands, Bukkit::getPlayer);
        this.replayFiles = LocalReplayFiles.of(plugin);
        this.commandNames = SpigotCommandNames.detect(plugin.getServer(), logger);
    }

    @Override
    protected void uploadReplaysTo(BackendConnections connections) {
        replaceReplayUploader(ModlBackendReplayUploader.direct(connections));
    }

    @Override
    protected void stopReplayUploads() {
        replaceReplayUploader(null);
    }

    @Override
    protected LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                         StaffModeConfig staffModeConfig, MemberActionSender actions,
                                                         Supplier<String> serverName, @Nullable MutedCommandGuard mutedCommands) {
        FreezeHandler freeze = new FreezeHandler(plugin, localeManager, pluginLogger, context.getScheduler(), chat);
        StaffModeHandler staffMode = new StaffModeHandler(plugin, freeze, localeManager, pluginLogger,
                staffModeConfig, context.getScheduler(), actions, serverName, chat);
        freezeHandler = freeze;
        freeze.register();
        if (mutedCommands != null) {
            MemberChatGuard guard = new MemberChatGuard(plugin, localeManager, freeze.getFreezeCore(), mutedCommands, chat);
            memberChatGuard = guard;
            guard.register();
        }
        staffModeHandler = staffMode;
        staffMode.register();
        return new FeatureModerationOps(freeze.getFreezeCore(), staffMode.getCore());
    }

    @Override
    protected Collection<String> commandNames(String label) {
        return commandNames.of(label);
    }

    public static List<AnticheatIntegration> anticheatIntegrations(JavaPlugin plugin, boolean polarLoaderAvailable) {
        return Arrays.asList(
                PluginAnticheat.enabledPlugin(GrimHook.NAME, sink -> GrimHook.attach(plugin, sink)),
                PluginAnticheat.enabledPlugin(VulcanHook.NAME, sink -> VulcanHook.attach(plugin, sink)),
                PluginAnticheat.enabledPlugin(IntaveHook.NAME, sink -> IntaveHook.attach(plugin, sink)),
                PluginAnticheat.when(PolarHook.NAME, () -> polarLoaderAvailable || PolarHook.apiPresent(), PolarHook::attach));
    }

    public void anticheatLoaded() {
        context.getScheduler().runOnMainThread(this::refreshAnticheats);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void pluginEnabled(PluginEnableEvent event) {
        if (event.getPlugin() == plugin) return;
        refreshAnticheats();
        if (SpigotVoice.isVoicePlugin(event.getPlugin())) {
            SpigotVoice.registerBridge(plugin, pluginLogger);
            refreshVoiceIntegrations();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void pluginDisabled(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) return;
        context.getScheduler().runLater(this::refreshAnticheats, 1L);
        if (SpigotVoice.isVoicePlugin(event.getPlugin())) context.getScheduler().runLater(this::refreshVoiceIntegrations, 1L);
    }

    @Override
    protected VoicePlatform voicePlatform() {
        return new SpigotVoice(plugin, context.getScheduler(), chat);
    }

    @Override
    protected void applyReplaySettings(FeatureSettings previous, FeatureSettings next) {
        SpigotReplays running = recorder;
        if (!next.isReplaysEnabled()) {
            stopRecorder();
            return;
        }
        if (running != null) {
            running.retune(next);
            return;
        }
        if (!supportsReplays()) {
            if (!packetEventsMissingNoticed) pluginLogger.warning(PACKET_EVENTS_MISSING);
            packetEventsMissingNoticed = true;
            return;
        }
        SpigotReplays started = SpigotReplays.start(plugin, next, context.getScheduler(), pluginLogger, () -> replayUploader,
                context.getMinecraftVersion(), replayFiles, evidenceBudget.share(EvidenceKind.REPLAY, next.memoryBudgetBytes()));
        recorder = started;
        replays.use(started);
    }

    @Override
    protected boolean supportsReplays() {
        return SpigotReplays.packetEventsReady();
    }

    @Override
    protected long replayMemoryLimitBytes() {
        SpigotReplays running = recorder;
        return running == null ? 0L : running.memoryLimitBytes();
    }

    private void stopRecorder() {
        SpigotReplays running = detachRecorder();
        if (running == null) return;
        stoppingRecorders.add(running);
        try {
            context.getScheduler().runAsync(() -> finishStopping(running));
        } catch (RuntimeException notScheduled) {
            finishStopping(running);
        }
    }

    private void finishStopping(SpigotReplays stopping) {
        try {
            stopping.awaitShutdown();
        } finally {
            stoppingRecorders.remove(stopping);
        }
    }

    private void awaitPendingStops() {
        for (SpigotReplays stopping : new ArrayList<>(stoppingRecorders)) finishStopping(stopping);
    }

    private @Nullable SpigotReplays detachRecorder() {
        SpigotReplays running = recorder;
        recorder = null;
        replays.use(null);
        if (running != null) running.detach();
        evidenceBudget.share(EvidenceKind.REPLAY, 0L);
        return running;
    }

    @Override
    protected void registerPlatformEvents() {
        cleanupTask = context.getScheduler().runTimerAsync(() -> replayFiles.sweep(System.currentTimeMillis()),
                LocalMediaFiles.SWEEP_DELAY_SECONDS, LocalMediaFiles.SWEEP_PERIOD_SECONDS, TimeUnit.SECONDS);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player online : Bukkit.getOnlinePlayers()) {
            playerJoined(online.getUniqueId());
        }
    }

    @Override
    protected void registerServerCommand(FeaturesLocaleManager localeManager) {
        PluginCommand command = plugin.getCommand("modlserver");
        if (command == null) {
            pluginLogger.warning("[server-features] /modlserver is missing from plugin.yml, reload command unavailable");
            return;
        }
        ModlServerCommand executor = new ModlServerCommand(
                new FeaturesReloadPresenter(localeManager, this::reload), commandOrigins, chat);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
        configuredCommands.add(command);
    }

    @Override
    protected void registerProxyCommand(CoreLink coreLink, FeaturesLocaleManager localeManager) {
        PluginCommand command = plugin.getCommand("proxycmd");
        if (command == null) {
            pluginLogger.warning("[server-features] /proxycmd is missing from plugin.yml, proxy command unavailable");
            return;
        }
        command.setExecutor(new ProxyCmdCommand(localeManager, pluginLogger, context.getScheduler(), coreLink,
                commandOrigins, Bukkit::getConsoleSender, chat));
        configuredCommands.add(command);
    }

    @Override
    protected void onDisable() {
        removeListenersAndCommands();
        SpigotReplays running = detachRecorder();
        if (running != null) running.awaitShutdown();
        awaitPendingStops();
        FeatureTask cleanup = cleanupTask;
        cleanupTask = null;
        if (cleanup != null) context.getScheduler().cancelTask(cleanup);
        closeReplayUploader();
        StaffModeHandler staffMode = staffModeHandler;
        staffModeHandler = null;
        if (staffMode != null) staffMode.shutdown();
        if (context.getScheduler() instanceof SpigotFeatureScheduler) {
            ((SpigotFeatureScheduler) context.getScheduler()).shutdown();
        }
    }

    private void removeListenersAndCommands() {
        HandlerList.unregisterAll(this);
        for (PluginCommand command : configuredCommands) {
            command.setExecutor(null);
            command.setTabCompleter(null);
        }
        configuredCommands.clear();
        MemberChatGuard guard = memberChatGuard;
        memberChatGuard = null;
        if (guard != null) guard.unregister();
        FreezeHandler freeze = freezeHandler;
        freezeHandler = null;
        if (freeze != null) freeze.unregister();
    }

    private void replaceReplayUploader(@Nullable ModlBackendReplayUploader next) {
        ModlBackendReplayUploader previous = swapReplayUploader(next);
        if (previous != null) previous.close();
    }

    private void closeReplayUploader() {
        ModlBackendReplayUploader previous = swapReplayUploader(null);
        if (previous != null) previous.awaitClosed(UPLOAD_SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS);
    }

    private synchronized @Nullable ModlBackendReplayUploader swapReplayUploader(@Nullable ModlBackendReplayUploader next) {
        ModlBackendReplayUploader previous = replayUploader;
        replayUploader = next;
        return previous;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void trackJoin(PlayerJoinEvent event) {
        playerJoined(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void trackQuit(PlayerQuitEvent event) {
        playerLeft(event.getPlayer().getUniqueId());
    }
}
