package gg.modl.minecraft.core.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.SyncRequest;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.connection.BackendReachability;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.http.ApiFailures;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.chat.ChatInputManager;

import static gg.modl.minecraft.core.util.Java8Collections.orTimeout;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import org.jspecify.annotations.Nullable;
import java.util.stream.Collectors;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;

public class SyncService {
    private static final int INITIAL_SYNC_DELAY_SECONDS = 5;
    private static final long FALLBACK_FETCH_INTERVAL_SECONDS = 60, MAINTENANCE_INTERVAL_SECONDS = 60;
    private static final long SYNC_HTTP_TIMEOUT_SECONDS = 5, SYNC_TASK_TIMEOUT_SECONDS = 10, EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS = 5;

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final Cache cache;
    private final PluginLogger logger;
    private final boolean debugMode;
    private final PanelUrl panelUrl;
    private final @Nullable String serverInstanceId;
    private final BackendReachability reachability;
    private final ChatInputManager chatInput;

    private final PunishmentExecutor punishmentExecutor;
    private final NotificationService notificationService;
    private final AppealCodeMessages appealCodeMessages;
    private final LogUploadService logUploadService;
    private final StaffSyncProcessor staffSyncProcessor;
    private final Staff2faSyncProcessor staff2faSyncProcessor;
    private final RefreshCoordinator refreshCoordinator;

    private volatile String lastSyncTimestamp = Instant.now().toString();
    private volatile @Nullable ScheduledExecutorService syncExecutor;
    private volatile @Nullable ExecutorService taskExecutor;
    private final LoginStatWipes loginStatWipes;
    private volatile boolean isRunning = false;
    private volatile boolean realtimeConnected = false;
    private volatile boolean syncOwed = false;
    private final AtomicBoolean baselinePending = new AtomicBoolean(false);

    public SyncService(SyncServiceContext context) {
        this.platform = context.getPlatform();
        this.httpClientHolder = context.getHttpClientHolder();
        this.cache = context.getCache();
        this.logger = context.getLogger();
        this.debugMode = context.isDebugMode();
        this.panelUrl = context.getPanelUrl();
        this.serverInstanceId = context.getServerInstanceId();
        this.reachability = context.getReachability();
        this.chatInput = context.getChatInputManager();

        this.punishmentExecutor = new PunishmentExecutor(platform, httpClientHolder, cache, logger,
                context.getPunishmentMessageService(), debugMode);
        this.notificationService = new NotificationService(platform, httpClientHolder, cache, logger,
                context.getLocaleManager(), context.getPanelUrl(), context.getStaffAudiences(), context.getTargetCommand(),
                debugMode);
        this.appealCodeMessages = new AppealCodeMessages(platform, context.getPunishmentMessageService(),
                context.getReplays(), logger);
        this.logUploadService = new LogUploadService(httpClientHolder, context.getChatCommandLogService(), logger, debugMode);
        this.staffSyncProcessor = new StaffSyncProcessor(platform, cache, logger, context.getLocaleManager(),
                context.getStaff2faService());
        this.staff2faSyncProcessor = new Staff2faSyncProcessor(platform, cache, logger, context.getLocaleManager(),
                context.getStaff2faService());
        this.refreshCoordinator = new RefreshCoordinator(context.getStaffPermissionService(), httpClientHolder,
                this::scheduleRefreshRetry, logger, debugMode);
        this.loginStatWipes = new LoginStatWipes(httpClientHolder, logger, System::currentTimeMillis);
    }

    private boolean scheduleRefreshRetry(Runnable retry, long delaySeconds) {
        ScheduledExecutorService executor = syncExecutor;
        if (!isRunning || executor == null || executor.isShutdown()) return false;
        try {
            return !executor.schedule(retry, delaySeconds, TimeUnit.SECONDS).isCancelled();
        } catch (RejectedExecutionException stopping) {
            return false;
        }
    }

    public interface PunishmentTypesRefreshListener {
        void onPunishmentTypesRefreshed(List<PunishmentTypesResponse.PunishmentTypeData> types);
    }

    public void addPunishmentTypesListener(PunishmentTypesRefreshListener listener) {
        refreshCoordinator.addPunishmentTypesListener(listener);
    }

    public void start() {
        if (isRunning) {
            logger.warning("Sync service is already running");
            return;
        }

        this.lastSyncTimestamp = Instant.now().toString();
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(r, "modl-sync");
            t.setDaemon(true);
            return t;
        });
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.syncExecutor = scheduler;
        this.taskExecutor = new ThreadPoolExecutor(0, 4, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(), r -> {
            Thread t = new Thread(r, "modl-sync-task");
            t.setDaemon(true);
            return t;
        });
        notificationService.setExecutor(scheduler);
        Scheduling.withFixedDelay(scheduler, this::runPeriodicSync,
                INITIAL_SYNC_DELAY_SECONDS, FALLBACK_FETCH_INTERVAL_SECONDS, TimeUnit.SECONDS, logger);
        Scheduling.withFixedDelay(scheduler, this::runMaintenance,
                MAINTENANCE_INTERVAL_SECONDS, MAINTENANCE_INTERVAL_SECONDS, TimeUnit.SECONDS, logger);
        logUploadService.start();
        isRunning = true;
        if (debugMode) logger.info("modl sync service started: websocket-push driven (fallback fetch every " + FALLBACK_FETCH_INTERVAL_SECONDS + "s while disconnected)");
    }

    public void stop() {
        if (!isRunning) return;
        isRunning = false;

        ScheduledExecutorService scheduler = syncExecutor;
        if (scheduler != null) scheduler.shutdown();
        logUploadService.stop();
        if (scheduler != null) awaitStopped(scheduler);
        ExecutorService tasks = taskExecutor;
        if (tasks != null) tasks.shutdownNow();
        if (debugMode) logger.info("modl sync service stopped");
    }

    private static void awaitStopped(ExecutorService stopping) {
        try {
            if (!stopping.awaitTermination(EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) stopping.shutdownNow();
        } catch (InterruptedException e) {
            stopping.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void setRealtimeConnected(boolean connected) {
        this.realtimeConnected = connected;
    }

    void runPeriodicSync() {
        if (realtimeConnected && !syncOwed) {
            if (debugMode) logger.info("Skipping fallback fetch; websocket connected");
            return;
        }
        performSync();
    }

    private void runMaintenance() {
        try {
            for (CachedProfile profile : cache.getRegistry().getAllProfiles()) {
                profile.cleanupExpiredNotifications();
            }
            chatInput.cleanupExpired();
        } catch (Exception e) {
            logger.warning("Sync maintenance pass failed: " + e.getMessage());
        }
    }

    public void runBaselineFetch(String reason) {
        ScheduledExecutorService executor = syncExecutor;
        if (!isRunning || executor == null || executor.isShutdown()) {
            if (debugMode) logger.info("Skipping baseline fetch while sync service is stopped: " + reason);
            return;
        }

        try {
            if (!baselinePending.compareAndSet(false, true)) {
                if (debugMode) logger.info("Coalescing baseline fetch while another is pending: " + reason);
                return;
            }
            executor.execute(() -> {
                baselinePending.set(false);
                if (debugMode) logger.info("Running baseline fetch: " + reason);
                performSync();
            });
        } catch (RejectedExecutionException e) {
            baselinePending.set(false);
            if (debugMode) logger.warning("Baseline fetch rejected: " + e.getMessage());
        }
    }

    private void performSync() {
        syncOwed = !syncAndApply();
    }

    private boolean syncAndApply() {
        ExecutorService tasks = taskExecutor;
        if (tasks == null) return false;
        Future<Boolean> applied;
        try {
            applied = tasks.submit(this::requestAndApply);
        } catch (RejectedExecutionException busy) {
            logger.debug("Sync skipped: every sync worker is busy or modl is stopping");
            return false;
        }
        try {
            return applied.get(SYNC_TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            logger.warning("Sync task timed out, cancelling...");
            applied.cancel(true);
        } catch (InterruptedException e) {
            applied.cancel(true);
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.severe("Sync task failed: " + e.getMessage());
        }
        return false;
    }

    private boolean requestAndApply() {
        try {
            Collection<AbstractPlayer> onlinePlayers = platform.getOnlinePlayers();
            SyncRequest request = buildSyncRequest(onlinePlayers);
            HeldMutes heldMutes = HeldMutes.of(onlinePlayers, cache);

            SyncResponse response = orTimeout(httpClientHolder.getClient().sync(request),
                SYNC_HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .join();
            reachability.answered();
            handleSyncResponse(response, reportedIpsOf(request.getOnlinePlayers()), heldMutes);
            return true;
        } catch (CompletionException e) {
            handleSyncException(e);
        } catch (Exception e) {
            logger.warning("Sync request failed: " + e.getMessage());
        } catch (Throwable t) {
            logger.severe("Error during sync: " + t.getMessage());
        }
        return false;
    }

    private SyncRequest buildSyncRequest(Collection<AbstractPlayer> onlinePlayers) {
        return new SyncRequest(lastSyncTimestamp, buildOnlinePlayersList(onlinePlayers), platform.getServerName(),
                serverInstanceId);
    }

    private void handleSyncException(CompletionException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        if (cause instanceof PanelUnavailableException || cause instanceof TimeoutException
                || ApiFailures.isBackendRefusal(cause)) {
            logger.debug("Sync request failed: " + cause);
            if (BackendReachability.isUnreachable(cause)) reachability.unreachable();
            else reachability.answered();
            return;
        }
        logger.warning("Sync request failed: " + cause.getMessage());
    }

    private static List<SyncRequest.OnlinePlayer> buildOnlinePlayersList(Collection<AbstractPlayer> onlinePlayers) {
        return onlinePlayers.stream()
                .map(player -> new SyncRequest.OnlinePlayer(player.getUuid().toString(), player.getName(),
                        player.getIpAddress()))
                .collect(Collectors.toList());
    }

    static Map<UUID, @Nullable String> reportedIpsOf(List<SyncRequest.OnlinePlayer> reported) {
        Map<UUID, @Nullable String> ips = new HashMap<>();
        for (SyncRequest.OnlinePlayer player : reported) ips.put(UUID.fromString(player.getUuid()), player.getIpAddress());
        return ips;
    }

    private void handleSyncResponse(SyncResponse response, Map<UUID, @Nullable String> reportedIps, HeldMutes heldMutes) {
        this.lastSyncTimestamp = response.getTimestamp();
        SyncResponse.SyncData data = response.getData();
        if (panelUrl.update(data.getPanelUrl()) && debugMode) logger.info("Panel URL changed to " + panelUrl.get());

        for (SyncResponse.ModifiedPunishment modified : data.getRecentlyModifiedPunishments()) punishmentExecutor.processModifiedPunishment(modified);
        for (SyncResponse.PendingPunishment pending : data.getPendingPunishments()) punishmentExecutor.processPendingPunishment(pending);
        if (data.getInForce() != null) punishmentExecutor.reconcileInForce(data.getInForce(), heldMutes);

        staffSyncProcessor.processActiveStaff(data.getActiveStaffMembers(), reportedIps);

        for (SyncResponse.PlayerNotification notification : data.getPlayerNotifications()) notificationService.processPlayerNotification(notification);

        if (data.getStaffNotifications() != null) {
            for (SyncResponse.StaffNotification staffNotif : data.getStaffNotifications()) notificationService.processStaffNotification(staffNotif);
        }

        refreshCoordinator.onSyncTimestamps(data.getStaffPermissionsUpdatedAt(), data.getPunishmentTypesUpdatedAt());

        staff2faSyncProcessor.processVerifications(data.getStaff2faVerifications());
    }

    public void setStatWipeExecutor(@Nullable StatWipeExecutor executor) {
        loginStatWipes.use(executor);
    }

    public boolean startStatWipesAtLogin(Collection<SyncResponse.PendingStatWipe> statWipes) {
        return loginStatWipes.start(statWipes);
    }

    public void deliverPendingNotifications(UUID playerUuid) {
        notificationService.deliverPendingNotifications(playerUuid);
    }

    public boolean submitRealtimeApply(Runnable apply) {
        ScheduledExecutorService executor = syncExecutor;
        if (!isRunning || executor == null || executor.isShutdown()) return false;
        try {
            executor.execute(apply);
            return true;
        } catch (RejectedExecutionException e) {
            if (debugMode) logger.warning("Realtime apply rejected: " + e.getMessage());
            return false;
        }
    }

    public void applyPendingPunishment(SyncResponse.PendingPunishment pending) {
        punishmentExecutor.processPendingPunishment(pending);
    }

    public void applyModifiedPunishment(SyncResponse.ModifiedPunishment modified) {
        punishmentExecutor.processModifiedPunishment(modified);
    }

    public void applyMuteChannelChange(MuteChannelChange change) {
        punishmentExecutor.changeMuteChannels(change);
    }

    public void applyPlayerNotification(SyncResponse.PlayerNotification notification) {
        notificationService.processPlayerNotification(notification);
    }

    public void applyAppealCode(UUID player, WaitingAppealCode code) {
        appealCodeMessages.tell(player, listOf(code));
    }

    public void tellAppealCodesAfterJoin(UUID player, List<WaitingAppealCode> codes) {
        ScheduledExecutorService executor = syncExecutor;
        if (executor != null) appealCodeMessages.tellAfterJoin(executor, player, codes);
    }

    public void applyStaffNotification(SyncResponse.StaffNotification notification) {
        notificationService.processStaffNotification(notification);
    }

    public void applyStaff2faVerification(SyncResponse.Staff2faVerification verification) {
        staff2faSyncProcessor.processVerifications(listOf(verification));
    }

    public void refreshStaffPermissionsNow() {
        refreshCoordinator.refreshStaffPermissions();
    }

    public void refreshPunishmentTypesNow() {
        refreshCoordinator.refreshPunishmentTypes();
    }
}
