package gg.modl.minecraft.core;

import gg.modl.minecraft.core.chat.live.ChatScreeningNotice;
import gg.modl.minecraft.core.chat.live.LiveRulesFetcher;
import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.connection.BackendLinkWatch;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.login.InvalidNameNotice;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.network.link.NetworkCoreLink;
import gg.modl.minecraft.core.network.link.StandaloneCoreLink;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.RealtimeEndNotice;
import gg.modl.minecraft.core.realtime.RealtimeTopics;
import gg.modl.minecraft.core.realtime.SyncPushHandler;
import gg.modl.minecraft.core.selfupdate.SelfUpdateChannel;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.sync.SyncServiceContext;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.session.SessionRecorder;
import gg.modl.minecraft.core.session.ServerSwitchService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.TeardownStack;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import lombok.AccessLevel;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import gg.modl.minecraft.core.http.HttpManager;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Getter
public final class BackendServices {
    private static final String SESSION_RECORDER_THREAD = "modl-session-recorder";

    private final @Nullable String serverInstanceId;
    private final SyncService syncService;
    private final LoginCheck loginCheck;
    private final PlayerSessionService playerSessionService;
    private final ServerSwitchService serverSwitchService;
    private final FeatureSettingsChannel featureSettings;
    @Getter(AccessLevel.NONE)
    private final PluginLoader core;
    @Getter(AccessLevel.NONE)
    private final @Nullable RealtimeConnection realtimeConnection;
    @Getter(AccessLevel.NONE)
    private final @Nullable NetworkCoreLink networkCoreLink;
    @Getter(AccessLevel.NONE)
    private final @Nullable StandaloneCoreLink standaloneCoreLink;
    @Getter(AccessLevel.NONE)
    private final TeardownStack teardown;
    @Getter(AccessLevel.NONE)
    private boolean stopped;

    static BackendServices create(PluginLoader core, BackendSession session) {
        TeardownStack teardown = new TeardownStack(core.getLogger());
        try {
            return new BackendServices(teardown, core, session);
        } catch (RuntimeException | Error failure) {
            teardown.unwind();
            throw failure;
        }
    }

    private BackendServices(TeardownStack teardown, PluginLoader core, BackendSession session) {
        this.teardown = teardown;
        this.core = core;
        this.serverInstanceId = session.serverInstanceId();
        PluginLogger logger = core.getLogger();
        Platform platform = core.getPlatform();
        HttpClientHolder httpClientHolder = core.getHttpClientHolder();

        HttpManager httpManager = new HttpManager(session.getConnections(), core.isDebugMode());
        teardown.push("stop the HTTP client", httpManager::shutdown);
        session.resolvePanelUrl(core.getPanelUrl());
        httpClientHolder.connect(httpManager.getHttpClient());
        teardown.push("disconnect the HTTP client", httpClientHolder::disconnect);
        core.getImportBackend().connect(session.getConnections());
        teardown.push("disconnect the import uploads", core.getImportBackend()::disconnect);
        if (core.isDebugMode()) {
            logger.info("modl configuration:");
            logger.info("  API URL: " + httpManager.getApiUrl());
        }

        BackendLinkWatch linkWatch = new BackendLinkWatch(logger, session.getConnections()::baseUrl,
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
        this.syncService = new SyncService(SyncServiceContext.builder()
                .platform(platform)
                .httpClientHolder(httpClientHolder)
                .cache(core.getCache())
                .logger(logger)
                .localeManager(core.getLocaleManager())
                .panelUrl(core.getPanelUrl())
                .serverInstanceId(serverInstanceId)
                .debugMode(core.isDebugMode())
                .staff2faService(core.getStaff2faService())
                .chatCommandLogService(core.getChatCommandLogService())
                .punishmentMessageService(core.getPunishmentMessageService())
                .staffPermissionService(core.getStaffPermissionService())
                .staffAudiences(core.getStaffAudiences())
                .chatInputManager(core.getPluginServices().getChatInputManager())
                .reachability(linkWatch)
                .targetCommand(core.targetCommand())
                .replays(core.getPluginServices()::getReplayService)
                .build());
        teardown.push("stop the sync service", syncService::stop);

        Set<Topic> syncTopics = grantedSyncTopics(session.getStartup());
        Set<Topic> networkTopics = platform.hostsNetworkMembers()
                ? RealtimeTopics.coreNetworkTopicsGrantedBy(session.getStartup())
                : RealtimeTopics.hostedCaptureTopicsGrantedBy(session.getStartup());
        Set<Topic> featureTopics = RealtimeTopics.featureTopicsGrantedBy(session.getStartup());
        this.featureSettings = new FeatureSettingsChannel(logger, core.getChatCommandLogService()::logsChat);
        this.realtimeConnection = createRealtimeConnection(httpManager, session.getStartup(), syncTopics,
                RealtimeTopics.union(RealtimeTopics.union(networkTopics, featureTopics),
                        RealtimeTopics.serverUpdateTopicsGrantedBy(session.getStartup())));
        if (realtimeConnection != null) realtimeConnection.addListener(linkWatch);
        if (realtimeConnection != null && !featureTopics.isEmpty()) featureSettings.attachTo(realtimeConnection);
        if (realtimeConnection != null) {
            teardown.push("stop reporting the update state",
                    SelfUpdateChannel.attach(session.getConnections().updates(), realtimeConnection));
        }
        teardown.push("stop reporting chat logging changes",
                core.getChatCommandLogService().onChatLoggingChanged(featureSettings::statusChanged));
        if (realtimeConnection != null) teardown.push("stop the realtime client", realtimeConnection::stop);
        if (realtimeConnection != null) {
            teardown.push("stop resuming realtime with a renewed API key",
                    httpManager.getConnections().onKeyAccepted(realtimeConnection::resumeWithNewKey));
            teardown.push("stop reconnecting realtime when the panel restarts",
                    httpManager.getConnections().onBackendRestarted(realtimeConnection::reconnectNow));
        }
        teardown.push("stop treating version refusals as answers",
                session.getConnections().onVersionRefused(linkWatch::refused));
        teardown.push("silence the backend link notices", linkWatch::stop);
        this.networkCoreLink = realtimeConnection != null && platform.hostsNetworkMembers() && !networkTopics.isEmpty()
                ? NetworkCoreLink.builder()
                        .connection(realtimeConnection)
                        .executor(core.getMemberActionExecutor())
                        .publisher(core.getModerationPublisher())
                        .availability(core.getNetworkAvailability())
                        .platform(platform)
                        .featureSettings(featureSettings)
                        .voiceMutes(core.getVoiceMuteRoster())
                        .chatMutes(core.getChatMuteRoster())
                        .voiceEvidence(featureSettings::voiceEvidenceEnabled)
                        .voiceWindowMillis(featureSettings::voiceWindowMillis)
                        .replaysEnabled(featureSettings::replaysEnabled)
                        .logger(logger)
                        .build()
                : null;

        core.loadServerState(syncService);

        this.standaloneCoreLink = realtimeConnection != null && !platform.hostsNetworkMembers() && !networkTopics.isEmpty()
                ? new StandaloneCoreLink(realtimeConnection, platform, featureSettings, logger)
                : null;

        LiveRulesFetcher liveRules = new LiveRulesFetcher(httpManager.getLiveModerationClient(), core.getLiveChatRules(), logger);
        teardown.push("stop applying the live chat rules", featureSettings.onLiveSettings(liveRules::apply));
        teardown.push("forget the live chat rules", liveRules::stop);
        ChatScreeningNotice screeningNotice = new ChatScreeningNotice(platform, core.getLocaleManager(),
                core.getPanelUrl());
        teardown.push("stop showing the chat screening notice", featureSettings.onLiveSettings(screeningNotice::apply));

        LoginMessages loginMessages = new LoginMessages(core.getLocaleManager());
        this.loginCheck = LoginCheck.builder()
                .httpClientHolder(httpClientHolder)
                .admissions(core.getAdmissions())
                .loginSkins(core.getLoginSkins())
                .messages(loginMessages)
                .punishmentMessages(core.getPunishmentMessageService())
                .syncService(syncService)
                .forwardedAddressNotice(core.getForwardedAddressNotice())
                .invalidNameNotice(new InvalidNameNotice(logger))
                .serverName(platform::getServerName)
                .logger(logger)
                .build();
        SessionRecorder sessionRecorder = SessionRecorder.builder()
                .platform(platform)
                .httpClientHolder(httpClientHolder)
                .registry(core.getCachedProfileRegistry())
                .syncService(syncService)
                .messages(loginMessages)
                .punishmentMessages(core.getPunishmentMessageService())
                .liveRules(core.getLiveChatRules())
                .retries(newSessionRecorderThread())
                .logger(logger)
                .build();
        teardown.push("stop recording player sessions", sessionRecorder::shutdown);
        this.playerSessionService = PlayerSessionService.builder()
                .platform(platform)
                .cache(core.getCache())
                .localeManager(core.getLocaleManager())
                .staff2faService(core.getStaff2faService())
                .syncService(syncService)
                .httpClientHolder(httpClientHolder)
                .moderation(core.getModeration())
                .registry(core.getCachedProfileRegistry())
                .verifiedStaff(core.getPluginServices())
                .admissions(core.getAdmissions())
                .loginSkins(core.getLoginSkins())
                .messages(loginMessages)
                .recorder(sessionRecorder)
                .chatInput(core.getPluginServices().getChatInputManager())
                .replays(core.getPluginServices()::getReplayService)
                .screeningNotice(screeningNotice)
                .liveRules(core.getLiveChatRules())
                .build();
        this.serverSwitchService = new ServerSwitchService(httpClientHolder, core.getCache(), core.getLocaleManager(),
                platform, core.getPluginServices());
    }

    private static ScheduledExecutorService newSessionRecorderThread() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, SESSION_RECORDER_THREAD);
            thread.setDaemon(true);
            return thread;
        });
    }

    public synchronized void onShutdown(String description, Runnable undo) {
        if (stopped) throw new IllegalStateException("the backend services are already stopped");
        teardown.push(description, undo);
    }

    void start() {
        syncService.start();
        NetworkCoreLink link = networkCoreLink;
        if (link != null) onShutdown("stop the network link", link.install(syncService, core.getPluginServices()));
        StandaloneCoreLink standalone = standaloneCoreLink;
        if (standalone != null) onShutdown("stop the standalone link", standalone.install());
        startRealtimeConnection();
        playerSessionService.adoptConnectedPlayers();
    }

    public void answerVoiceCapturesWith(VoiceCaptureHandler handler) {
        StandaloneCoreLink standalone = standaloneCoreLink;
        if (standalone != null) onShutdown("stop answering the panel's voice captures", standalone.answerCapturesWith(handler));
    }

    void shutdown() {
        synchronized (this) {
            stopped = true;
        }
        teardown.unwind();
    }

    private Set<Topic> grantedSyncTopics(StartupResponse startupResponse) {
        boolean localEnabled = core.getConfigManager().getRealtimeConfig() != null
                && core.getConfigManager().getRealtimeConfig().isEnabled();
        return localEnabled ? RealtimeTopics.syncTopicsGrantedBy(startupResponse) : Collections.<Topic>emptySet();
    }

    private @Nullable RealtimeConnection createRealtimeConnection(HttpManager httpManager, StartupResponse startupResponse,
                                                                  Set<Topic> syncTopics, Set<Topic> networkTopics) {
        Set<Topic> topics = RealtimeTopics.union(syncTopics, networkTopics);
        if (topics.isEmpty()) {
            if (core.isDebugMode()) {
                logger().info("[Realtime] Startup response did not enable realtime; staying on HTTP polling only");
            }
            return null;
        }
        try {
            RealtimeConnection connection = new RealtimeConnection(httpManager.getConnections(),
                    realtimeProtocolVersion(startupResponse), topics,
                    core.getPlatform()::getServerName, serverInstanceId, ServerRole.SERVER_ROLE_CORE, logger(),
                    core.isDebugMode());
            if (!syncTopics.isEmpty()) new SyncPushHandler(syncService, logger(), core.isDebugMode()).attachTo(connection);
            connection.addListener(new RealtimeEndNotice(logger()));
            return connection;
        } catch (RuntimeException | LinkageError failure) {
            logger().warning("[Realtime] Failed to initialize realtime client; falling back to HTTP polling: " + failure);
            return null;
        }
    }

    private static int realtimeProtocolVersion(StartupResponse startupResponse) {
        Integer advertised = startupResponse.getRealtimeProtocolVersion();
        return advertised != null ? advertised : 1;
    }

    private void startRealtimeConnection() {
        RealtimeConnection connection = realtimeConnection;
        if (connection == null) return;
        try {
            connection.start();
            if (core.isDebugMode()) logger().info("[Realtime] Client started beside authoritative HTTP polling");
        } catch (RuntimeException | LinkageError failure) {
            logger().warning("[Realtime] Failed to start realtime client; falling back to HTTP polling: " + failure);
        }
    }

    private PluginLogger logger() {
        return core.getLogger();
    }
}
