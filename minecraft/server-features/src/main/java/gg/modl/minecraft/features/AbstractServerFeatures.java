package gg.modl.minecraft.features;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.ServerFeaturesManagedConfigs;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.moderation.LocalModerationOps;
import gg.modl.minecraft.features.moderation.ModerationReconciler;
import gg.modl.minecraft.features.replay.MemberReplayCapture;
import gg.modl.minecraft.features.replay.SwitchableReplayService;
import gg.modl.minecraft.features.reporter.AutoReporter;
import gg.modl.minecraft.features.reporter.TicketCreator;
import gg.modl.minecraft.features.reporter.detection.ViolationTracker;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.minecraft.features.reporter.hook.ReportingFlagSink;
import gg.modl.minecraft.features.resource.FeaturesYamlResource;
import gg.modl.minecraft.features.statwipe.MemberStatWipeHandler;
import gg.modl.minecraft.features.statwipe.StatWipeHandler;
import gg.modl.minecraft.core.config.UnreadableConfigFile;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.config.yaml.ManagedConfig;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.feature.FeatureSettingsTarget;
import gg.modl.minecraft.core.feature.FeatureStatus;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.network.MemberStatWipes;
import gg.modl.minecraft.core.network.ReplayCaptureHandler;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

public abstract class AbstractServerFeatures implements FeatureSettingsTarget {
    private static final long MEBIBYTE = 1024L * 1024L;
    private final List<FeaturesReloadStep> reloadSteps = new CopyOnWriteArrayList<>();
    private final OnlinePlayers onlinePlayers = new OnlinePlayers();
    private static final String EMPTY_SERVER_NAME_WARNING = "[server-features] server-name is empty in "
            + "server-features.yml; set it to this server's name in the proxy config so staff hotbar actions work.";

    protected final FeaturesPluginContext context;
    protected final PluginLogger pluginLogger;
    protected final ViolationTracker violationTracker = new ViolationTracker();
    protected final SwitchableReplayService replays = new SwitchableReplayService();

    @Getter protected final ServerFeaturesConfig featuresConfig;
    @Getter private final StatWipeHandler statWipeHandler;
    private volatile @Nullable StartedFeatures started;
    private volatile FeatureSettings settings = FeatureSettings.NONE;
    private volatile Runnable statusChanged = AbstractServerFeatures::nobodyListens;
    private volatile FeatureStatus status = new FeatureStatus(false, false, false, Collections.<String>emptyList(), 0);

    private final AnticheatRegistry anticheats;

    protected AbstractServerFeatures(FeaturesPluginContext context, ServerFeaturesConfig featuresConfig,
                                      PluginLogger pluginLogger, AnticheatRegistry anticheats) {
        this.context = context;
        this.featuresConfig = featuresConfig;
        this.pluginLogger = pluginLogger;
        this.anticheats = anticheats;
        this.statWipeHandler = new StatWipeHandler(pluginLogger, featuresConfig, context.getPlayerProvider());
    }

    public static ServerFeaturesConfig loadConfig(FeaturesResources resources, PluginLogger logger) {
        FeaturesYamlResource.ensureDefaultFile(resources, ServerFeaturesManagedConfigs.SERVER_FEATURES, logger);
        try {
            return ServerFeaturesConfig.load(resources.getDataFolder());
        } catch (UnreadableConfigFile unreadable) {
            logger.severe("[server-features] Failed to load " + unreadable.getFileName() + ": " + unreadable.getProblem());
            return new ServerFeaturesConfig();
        }
    }

    public void enableStandalone(TicketCreator ticketCreator, MemberActionSender localActions,
                                 Supplier<String> serverName, LocaleManager coreLocale) {
        startFeatures(ticketCreator, localActions, null, serverName, new FeaturesLocaleManager(coreLocale));
    }

    public void enableMember(TicketCreator ticketCreator, CoreLink coreLink, Supplier<String> serverName) {
        warnIfServerNameMissing();
        startFeatures(ticketCreator, coreLink, coreLink, serverName,
                FeaturesLocaleManager.forDataFolder(context.getDataFolder(), pluginLogger));
    }

    private void warnIfServerNameMissing() {
        if (!featuresConfig.hasServerName()) pluginLogger.warning(EMPTY_SERVER_NAME_WARNING);
    }

    private void startFeatures(TicketCreator ticketCreator, MemberActionSender actions, @Nullable CoreLink coreLink,
                               Supplier<String> serverName, FeaturesLocaleManager localeManager) {
        if (started != null) throw new IllegalStateException("the server features are already enabled");
        FeaturesYamlResource.ensureDefaultFile(context, ServerFeaturesManagedConfigs.STAFF_MODE, pluginLogger);
        StaffModeConfig staffModeConfig = StaffModeConfig.load(context.getDataFolder(), pluginLogger);
        violationTracker.startCleanupTask(context.getScheduler());

        LocalModerationOps moderationOps = startModerationHandlers(localeManager, staffModeConfig, actions,
                serverName, coreLink != null);
        AutoReporter autoReporter = new AutoReporter(pluginLogger, featuresConfig, ticketCreator, violationTracker,
                serverName, () -> settings.getAnticheatName());
        autoReporter.setReplayService(replays);
        ModerationReconciler moderationReconciler = ModerationReconciler.start(moderationOps, pluginLogger);

        started = new StartedFeatures(localeManager, staffModeConfig, autoReporter, moderationReconciler);
        anticheats.listen(this::anticheatsChanged);
        registerRuntimeHooks(localeManager, coreLink);
        applyReplaySettings(FeatureSettings.NONE, settings);
        featureStatusChanged();
    }

    @Override
    public final void applyFeatureSettings(FeatureSettings next) {
        context.getScheduler().runOnMainThread(() -> applyOnMainThread(next));
    }

    @Override
    public final FeatureStatus featureStatus() {
        return status;
    }

    @Override
    public final void reportStatusTo(Runnable listener) {
        statusChanged = listener;
    }

    protected final void featureStatusChanged() {
        boolean replaysSupported = supportsReplays();
        status = new FeatureStatus(replaysSupported, replays.isActive(), anticheats.active(), anticheats.detected(),
                replaysSupported ? (int) (replayMemoryLimitBytes() / MEBIBYTE) : 0);
        statusChanged.run();
    }

    protected final FeatureSettings settings() {
        return settings;
    }

    private void applyOnMainThread(FeatureSettings next) {
        FeatureSettings previous = settings;
        settings = next;
        if (started == null || previous.equals(next)) return;
        applyReplaySettings(previous, next);
        if (previous.isAnticheatIntegration() != next.isAnticheatIntegration()) applyAntiCheatHookSetting();
        featureStatusChanged();
    }

    private static void nobodyListens() {
    }

    public void disable() {
        StartedFeatures running = started;
        started = null;
        if (running != null) running.moderationReconciler.stop();
        onDisable();
        violationTracker.stopCleanupTask();
        anticheats.listen(null);
        anticheats.disable();
    }

    public FeatureScheduler getScheduler() {
        return context.getScheduler();
    }

    public ModerationReconciler getModerationReconciler() {
        return started().moderationReconciler;
    }

    public @Nullable ReplayService getReplayService() {
        return started == null ? null : replays;
    }

    public void uploadReplaysTo(BackendConnections connections) {
    }

    public void stopReplayUploads() {
    }

    public ReplayCaptureHandler memberReplayCaptures() {
        return new MemberReplayCapture(context.getPlayerProvider(), this::getReplayService, pluginLogger);
    }

    public MemberStatWipes memberStatWipes(Supplier<ModlHttpClient> httpClient, Supplier<String> serverName) {
        return new MemberStatWipeHandler(statWipeHandler, context.getScheduler(), httpClient, serverName, pluginLogger);
    }

    public int onlinePlayerCount() {
        return onlinePlayers.count();
    }

    protected void playerJoined(UUID uuid) {
        onlinePlayers.joined(uuid);
        StartedFeatures running = started;
        if (running != null) running.moderationReconciler.onJoin(uuid);
    }

    protected void playerLeft(UUID uuid) {
        onlinePlayers.left(uuid);
        violationTracker.resetPlayer(uuid);
        StartedFeatures running = started;
        if (running == null) return;
        running.autoReporter.clearCooldown(uuid);
        running.moderationReconciler.onQuit(uuid);
    }

    protected final @Nullable AutoReporter startedAutoReporter() {
        StartedFeatures running = started;
        return running == null ? null : running.autoReporter;
    }

    private void registerRuntimeHooks(FeaturesLocaleManager localeManager, @Nullable CoreLink coreLink) {
        applyAntiCheatHookSetting();
        registerPlatformEvents();
        registerServerCommand(localeManager);

        if (coreLink != null) {
            registerProxyCommand(coreLink, localeManager);
        }
    }

    public final void reload(Consumer<FeaturesReloadResult> done) {
        StartedFeatures running = started();
        FeatureScheduler scheduler = context.getScheduler();
        scheduler.runAsync(() -> {
            ReloadedFiles files = readReloadedFiles(running);
            scheduler.runOnMainThread(() -> {
                if (started != running) return;
                done.accept(applyReloadedFiles(running, files));
            });
        });
    }

    private ReloadedFiles readReloadedFiles(StartedFeatures running) {
        List<String> failures = new ArrayList<>();
        ServerFeaturesConfig featuresFile = rereadConfigFile(ServerFeaturesManagedConfigs.SERVER_FEATURES,
                ServerFeaturesConfig::load, failures);
        StaffModeConfig.Snapshot staffModeFile = rereadConfigFile(ServerFeaturesManagedConfigs.STAFF_MODE,
                StaffModeConfig::readSnapshot, failures);
        LocaleManager locale = null;

        try {
            locale = running.localeManager.loadReplacement();
        } catch (RuntimeException e) {
            pluginLogger.warning("[server-features] Failed to reload the locale file", e);
            failures.add("locale");
        }

        for (FeaturesReloadStep step : reloadSteps) {
            try {
                step.reload();
            } catch (RuntimeException e) {
                pluginLogger.warning("[server-features] Failed to reload " + step.name() + ": " + e.getMessage());
                failures.add(step.name());
            }
        }

        return new ReloadedFiles(featuresFile, staffModeFile, locale, failures);
    }

    private <T> @Nullable T rereadConfigFile(ManagedConfig config, ConfigFileReader<T> reader, List<String> failures) {
        String fileName = config.getFileName();
        try {
            FeaturesYamlResource.ensureDefaultFile(context, config, pluginLogger);
            return reader.read(context.getDataFolder());
        } catch (UnreadableConfigFile unreadable) {
            pluginLogger.warning("[server-features] Failed to reload " + fileName + ": " + unreadable.getProblem());
        } catch (RuntimeException e) {
            pluginLogger.warning("[server-features] Failed to reload " + fileName, e);
        }
        failures.add(fileName);
        return null;
    }

    private FeaturesReloadResult applyReloadedFiles(StartedFeatures running, ReloadedFiles files) {
        List<String> failures = new ArrayList<>(files.failures);
        List<String> restartRequired = new ArrayList<>();

        ServerFeaturesConfig featuresFile = files.featuresFile;
        if (featuresFile != null) {
            restartRequired.addAll(featuresConfig.settingsNeedingRestart(featuresFile));
            featuresConfig.applyReloadableSettings(featuresFile);
        }
        StaffModeConfig.Snapshot staffModeFile = files.staffModeFile;
        if (staffModeFile != null) running.staffModeConfig.use(staffModeFile);
        LocaleManager locale = files.locale;
        if (locale != null) running.localeManager.use(locale);

        try {
            applyAntiCheatHookSetting();
            featureStatusChanged();
        } catch (RuntimeException e) {
            pluginLogger.warning("[anticheat] Failed to reapply the anticheat hooks", e);
            failures.add("anticheat-hooks");
        }

        return new FeaturesReloadResult(failures, restartRequired);
    }

    public final void addReloadStep(FeaturesReloadStep step) {
        reloadSteps.add(step);
    }

    protected final void applyAntiCheatHookSetting() {
        if (!settings.isAnticheatIntegration()) {
            anticheats.disable();
            pluginLogger.debug("[anticheat] The anticheat integration is off in the panel");
            return;
        }
        anticheats.enable(new ReportingFlagSink(violationTracker, started().autoReporter, featuresConfig, pluginLogger));
    }

    public final void refreshAnticheats() {
        anticheats.refresh();
    }

    private void anticheatsChanged() {
        if (started == null) return;
        context.getScheduler().runOnMainThread(this::featureStatusChanged);
    }

    private StartedFeatures started() {
        StartedFeatures running = started;
        if (running == null) throw new IllegalStateException("the server features have not been enabled");
        return running;
    }

    protected abstract void registerServerCommand(FeaturesLocaleManager localeManager);

    protected abstract LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                                  StaffModeConfig staffModeConfig,
                                                                  MemberActionSender actions,
                                                                  Supplier<String> serverName,
                                                                  boolean coreOnAnotherServer);

    protected abstract void applyReplaySettings(FeatureSettings previous, FeatureSettings next);

    protected abstract boolean supportsReplays();

    protected abstract long replayMemoryLimitBytes();

    protected abstract void registerPlatformEvents();

    protected abstract void registerProxyCommand(CoreLink coreLink, FeaturesLocaleManager localeManager);

    protected abstract void onDisable();

    private static final class StartedFeatures {
        private final FeaturesLocaleManager localeManager;
        private final StaffModeConfig staffModeConfig;
        private final AutoReporter autoReporter;
        private final ModerationReconciler moderationReconciler;

        private StartedFeatures(FeaturesLocaleManager localeManager, StaffModeConfig staffModeConfig,
                                AutoReporter autoReporter, ModerationReconciler moderationReconciler) {
            this.localeManager = localeManager;
            this.staffModeConfig = staffModeConfig;
            this.autoReporter = autoReporter;
            this.moderationReconciler = moderationReconciler;
        }
    }

    private interface ConfigFileReader<T> {
        T read(Path dataFolder);
    }

    private static final class ReloadedFiles {
        private final @Nullable ServerFeaturesConfig featuresFile;
        private final StaffModeConfig.@Nullable Snapshot staffModeFile;
        private final @Nullable LocaleManager locale;
        private final List<String> failures;

        private ReloadedFiles(@Nullable ServerFeaturesConfig featuresFile, StaffModeConfig.@Nullable Snapshot staffModeFile,
                              @Nullable LocaleManager locale, List<String> failures) {
            this.featuresFile = featuresFile;
            this.staffModeFile = staffModeFile;
            this.locale = locale;
            this.failures = Collections.unmodifiableList(new ArrayList<>(failures));
        }
    }
}
