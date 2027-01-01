package gg.modl.minecraft.features;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.ServerFeaturesManagedConfigs;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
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
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.feature.FeatureSettingsTarget;
import gg.modl.minecraft.core.feature.FeatureStatus;
import gg.modl.minecraft.core.feature.ServerFeatureFacts;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.network.MemberStatWipes;
import gg.modl.minecraft.core.network.ReplayCaptureHandler;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.TeardownStack;
import gg.modl.minecraft.core.voice.LocaleVoiceTexts;
import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.features.voice.VoiceFeatureModule;
import gg.modl.minecraft.features.voice.evidence.MemberVoiceCapture;
import gg.modl.minecraft.features.voice.evidence.SwitchableVoiceService;
import gg.modl.minecraft.features.voice.evidence.VoiceClipUploads;
import gg.modl.minecraft.features.voice.evidence.VoiceEvidenceHost;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.minecraft.features.voice.VoiceMuteRosterReconciler;
import gg.modl.minecraft.features.voice.VoicePlatform;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoiceSettings;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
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
    protected final ViolationTracker violationTracker = new ViolationTracker(System::currentTimeMillis);
    protected final SwitchableReplayService replays = new SwitchableReplayService();
    protected final EvidenceMemoryBudget evidenceBudget = EvidenceMemoryBudget.forHeap(Runtime.getRuntime().maxMemory());
    private final SwitchableVoiceService voiceCaptures = new SwitchableVoiceService();
    private final VoiceClipUploads voiceUploads = new VoiceClipUploads();

    @Getter protected final ServerFeaturesConfig featuresConfig;
    @Getter private final StatWipeHandler statWipeHandler;
    private volatile @Nullable StartedFeatures started;
    private volatile FeatureSettings settings = FeatureSettings.NONE;
    private volatile Runnable statusChanged = AbstractServerFeatures::nobodyListens;
    private volatile FeatureStatus status = FeatureStatus.of(ServerFeatureFacts.NONE, null);

    private final AnticheatRegistry anticheats;
    private final List<ServerFeatureModule> modules = new CopyOnWriteArrayList<>();
    private volatile @Nullable VoiceFeatureModule voice;
    private volatile @Nullable MemberVoiceSink memberVoice;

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
            return ServerFeaturesConfig.load(resources.getDataFolder(), logger);
        } catch (UnreadableConfigFile unreadable) {
            logger.severe("[server-features] Failed to load " + unreadable.getFileName() + ": " + unreadable.getProblem());
            return ServerFeaturesConfig.packaged();
        }
    }

    public void enableStandalone(TicketCreator ticketCreator, MemberActionSender localActions,
                                 Supplier<String> serverName, LocaleManager coreLocale, VoiceMuteRoster voiceMutes,
                                 Supplier<Optional<String>> panelUrl, Supplier<@Nullable VoiceApi> voiceApi) {
        FeaturesLocaleManager localeManager = new FeaturesLocaleManager(coreLocale);
        prepareVoice(voiceMutes, localeManager, panelUrl, serverName, voiceApi);
        startFeatures(ticketCreator, localActions, null, null, serverName, localeManager);
    }

    public void enableMember(TicketCreator ticketCreator, CoreLink coreLink, Supplier<String> serverName,
                             PanelUrl panelUrl, Supplier<@Nullable VoiceApi> voiceApi) {
        warnIfServerNameMissing();
        FeaturesLocaleManager localeManager = FeaturesLocaleManager.forDataFolder(context.getDataFolder(), pluginLogger);
        VoiceMuteRoster roster = new VoiceMuteRoster(failure ->
                pluginLogger.warning("[voice] A mute change could not be applied to voice chat: " + failure));
        prepareVoice(roster, localeManager, panelUrl::known, serverName, voiceApi);
        ChatMuteRoster chatMutes = new ChatMuteRoster();
        memberVoice = new VoiceMuteRosterReconciler(roster, chatMutes);
        startFeatures(ticketCreator, coreLink, coreLink,
                new MutedCommandGuard(chatMutes, localeManager, panelUrl, this::commandNames), serverName, localeManager);
    }

    public @Nullable MemberVoiceSink memberVoice() {
        return memberVoice;
    }

    private void prepareVoice(VoiceMuteRoster roster, FeaturesLocaleManager localeManager,
                              Supplier<Optional<String>> panelUrl, Supplier<String> serverName,
                              Supplier<@Nullable VoiceApi> voiceApi) {
        VoicePlatform platform = voicePlatform();
        if (platform == null || platform.integrations().isEmpty()) return;
        LocaleVoiceTexts texts = new LocaleVoiceTexts(localeManager::shared, panelUrl);
        VoiceProcessingNotice notice = new VoiceProcessingNotice(platform.players(), texts);
        VoiceRuntime runtime = VoiceRuntime.builder()
                .integrations(platform.integrations())
                .roster(roster)
                .players(platform.players())
                .texts(texts)
                .sessions(notice)
                .logger(pluginLogger)
                .build();
        VoiceEvidenceHost evidence = VoiceEvidenceHost.builder()
                .runtime(runtime)
                .notice(notice)
                .scheduler(context.getScheduler())
                .players(context.getPlayerProvider())
                .share(evidenceBudget.share(EvidenceKind.VOICE, 0L))
                .files(LocalMediaFiles.voiceIn(context.getDataFolder()))
                .sender(voiceUploads)
                .serverName(serverName)
                .minecraftVersion(context.getMinecraftVersion())
                .exemptByPermission(platform::exemptByPermission)
                .backend(voiceApi)
                .logger(pluginLogger)
                .service(voiceCaptures)
                .build();
        voice = new VoiceFeatureModule(runtime, evidence, notice, this::voiceStatusChanged);
    }

    private void warnIfServerNameMissing() {
        if (!featuresConfig.hasServerName()) pluginLogger.warning(EMPTY_SERVER_NAME_WARNING);
    }

    private void startFeatures(TicketCreator ticketCreator, MemberActionSender actions, @Nullable CoreLink coreLink,
                               @Nullable MutedCommandGuard mutedCommands, Supplier<String> serverName, FeaturesLocaleManager localeManager) {
        if (started != null) throw new IllegalStateException("the server features are already enabled");
        FeaturesYamlResource.ensureDefaultFile(context, ServerFeaturesManagedConfigs.STAFF_MODE, pluginLogger);
        StaffModeConfig staffModeConfig = StaffModeConfig.load(context.getDataFolder(), pluginLogger);
        violationTracker.startCleanupTask(context.getScheduler());

        LocalModerationOps moderationOps = startModerationHandlers(localeManager, staffModeConfig, actions,
                serverName, mutedCommands);
        AutoReporter autoReporter = new AutoReporter(pluginLogger, featuresConfig, ticketCreator, violationTracker,
                serverName, () -> settings.getAnticheatName(), System::currentTimeMillis);
        autoReporter.setReplayService(replays);
        ModerationReconciler moderationReconciler = ModerationReconciler.start(moderationOps, pluginLogger);

        started = new StartedFeatures(localeManager, staffModeConfig, autoReporter, moderationReconciler);
        anticheats.listen(this::anticheatsChanged);
        modules.add(new AnticheatModule());
        modules.add(new ReplayModule());
        VoiceFeatureModule voiceModule = voice;
        if (voiceModule != null) {
            voiceModule.rankStaffTargetsBy(moderationOps::isTargeted);
            moderationOps.listenToTargets(voiceModule::staffTargetChanged);
            modules.add(voiceModule);
        }
        registerRuntimeHooks(localeManager, coreLink);
        eachModule("start", ServerFeatureModule::start);
        featureStatusChanged();
    }

    private List<String> eachModule(String step, Consumer<ServerFeatureModule> action) {
        return eachModule(modules, step, action);
    }

    private List<String> eachModule(List<ServerFeatureModule> targets, String step, Consumer<ServerFeatureModule> action) {
        List<String> failed = new ArrayList<>();
        for (ServerFeatureModule module : targets) {
            try {
                action.accept(module);
            } catch (RuntimeException | LinkageError failure) {
                pluginLogger.warning("[server-features] Could not " + step + " the " + module.name() + " feature", failure);
                failed.add(module.name());
            }
        }
        return failed;
    }

    @Override
    public final void applyFeatureSettings(FeatureSettings next) {
        context.getScheduler().runOnMainThread(() -> applyOnMainThread(next));
    }

    @Override
    public final void applyVoiceSettings(VoiceSettings next) {
        applyToModules("apply the voice settings to", module -> module.applyVoice(next));
    }

    @Override
    public final void applyLiveSettings(LiveSettingsSummary next) {
        applyToModules("apply the live moderation settings to", module -> module.applyLive(next));
    }

    @Override
    public final void applyWatchList(LiveWatchListEvent next) {
        context.getScheduler().runOnMainThread(() -> {
            if (started == null) return;
            eachModule("apply the watch list to", module -> module.applyWatchList(next));
        });
    }

    private void applyToModules(String step, Consumer<ServerFeatureModule> change) {
        context.getScheduler().runOnMainThread(() -> {
            if (started == null) return;
            eachModule(step, change);
            featureStatusChanged();
        });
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
        FeatureStatusReport report = new FeatureStatusReport();
        eachModule("read the status of", module -> module.describe(report));
        status = report.toStatus();
        statusChanged.run();
    }

    protected final FeatureSettings settings() {
        return settings;
    }

    private void applyOnMainThread(FeatureSettings next) {
        FeatureSettings previous = settings;
        settings = next;
        if (started == null || previous.equals(next)) return;
        eachModule("apply the panel settings to", module -> module.apply(previous, next));
        featureStatusChanged();
    }

    private static void nobodyListens() {
    }

    public void disable() {
        StartedFeatures running = started;
        started = null;
        TeardownStack teardown = new TeardownStack(pluginLogger);
        teardown.push("detach the anticheat integrations", this::detachAnticheats);
        teardown.push("stop the violation cleanup", violationTracker::stopCleanupTask);
        teardown.push("finish the voice clip uploads", voiceUploads::awaitStopped);
        teardown.push("stop the server features of this platform", this::onDisable);
        teardown.push("stop the server feature modules", this::stopModules);
        if (running != null) teardown.push("stop the moderation updates", running.moderationReconciler::stop);
        teardown.unwind();
    }

    private void detachAnticheats() {
        anticheats.listen(null);
        anticheats.disable();
    }

    private void stopModules() {
        List<ServerFeatureModule> running = new ArrayList<>(modules);
        modules.clear();
        Collections.reverse(running);
        eachModule(running, "stop", ServerFeatureModule::stop);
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

    public final void uploadEvidenceTo(BackendConnections connections) {
        voiceUploads.uploadTo(connections);
        uploadReplaysTo(connections);
    }

    public final void stopEvidenceUploads() {
        stopReplayUploads();
        voiceUploads.stop();
    }

    protected void uploadReplaysTo(BackendConnections connections) {
    }

    protected void stopReplayUploads() {
    }

    public VoiceCaptureService voiceCaptureService() {
        return voiceCaptures;
    }

    public ReplayCaptureHandler memberReplayCaptures() {
        return new MemberReplayCapture(context.getPlayerProvider(), this::getReplayService, pluginLogger);
    }

    public VoiceCaptureHandler hostedVoiceCaptures() {
        return new MemberVoiceCapture(voiceCaptures::current, pluginLogger, System::currentTimeMillis);
    }

    public MemberStatWipes memberStatWipes(Supplier<ModlHttpClient> httpClient, Supplier<String> serverName) {
        return new MemberStatWipeHandler(statWipeHandler, context.getScheduler(), httpClient, serverName, pluginLogger);
    }

    public int onlinePlayerCount() {
        return onlinePlayers.count();
    }

    protected void playerJoined(UUID uuid) {
        onlinePlayers.joined(uuid);
        eachModule("report a join to", module -> module.playerJoined(uuid));
        StartedFeatures running = started;
        if (running != null) running.moderationReconciler.onJoin(uuid);
    }

    protected void playerLeft(UUID uuid) {
        onlinePlayers.left(uuid);
        eachModule("report a quit to", module -> module.playerLeft(uuid));
        violationTracker.resetPlayer(uuid);
        StartedFeatures running = started;
        if (running == null) return;
        running.moderationReconciler.onQuit(uuid);
    }

    protected final @Nullable AutoReporter startedAutoReporter() {
        StartedFeatures running = started;
        return running == null ? null : running.autoReporter;
    }

    private void registerRuntimeHooks(FeaturesLocaleManager localeManager, @Nullable CoreLink coreLink) {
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
                dataFolder -> ServerFeaturesConfig.load(dataFolder, pluginLogger), failures);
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

        failures.addAll(eachModule("reapply", ServerFeatureModule::reapply));
        featureStatusChanged();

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

    public final void refreshVoiceIntegrations() {
        VoiceFeatureModule voiceModule = voice;
        if (voiceModule != null) voiceModule.reapply();
    }

    private void voiceStatusChanged() {
        if (started == null) return;
        context.getScheduler().runOnMainThread(this::featureStatusChanged);
    }

    protected @Nullable VoicePlatform voicePlatform() {
        return null;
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
                                                                  @Nullable MutedCommandGuard mutedCommands);

    protected Collection<String> commandNames(String label) {
        return Collections.singleton(label);
    }

    protected abstract void applyReplaySettings(FeatureSettings previous, FeatureSettings next);

    protected abstract boolean supportsReplays();

    protected abstract long replayMemoryLimitBytes();

    protected abstract void registerPlatformEvents();

    protected abstract void registerProxyCommand(CoreLink coreLink, FeaturesLocaleManager localeManager);

    protected abstract void onDisable();

    private final class ReplayModule implements ServerFeatureModule {
        @Override
        public String name() {
            return "replay";
        }

        @Override
        public void start() {
            applyReplaySettings(FeatureSettings.NONE, settings);
        }

        @Override
        public void apply(FeatureSettings previous, FeatureSettings next) {
            applyReplaySettings(previous, next);
        }

        @Override
        public void describe(FeatureStatusReport report) {
            boolean supported = supportsReplays();
            report.replays(supported, replays.isActive(), supported ? (int) (replayMemoryLimitBytes() / MEBIBYTE) : 0);
        }

        @Override
        public void stop() {
        }
    }

    private final class AnticheatModule implements ServerFeatureModule {
        @Override
        public String name() {
            return "anticheat-hooks";
        }

        @Override
        public void start() {
            applyAntiCheatHookSetting();
        }

        @Override
        public void apply(FeatureSettings previous, FeatureSettings next) {
            if (previous.isAnticheatIntegration() != next.isAnticheatIntegration()) applyAntiCheatHookSetting();
        }

        @Override
        public void reapply() {
            applyAntiCheatHookSetting();
        }

        @Override
        public void describe(FeatureStatusReport report) {
            report.anticheats(anticheats.active(), anticheats.detected());
        }

        @Override
        public void stop() {
        }
    }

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
