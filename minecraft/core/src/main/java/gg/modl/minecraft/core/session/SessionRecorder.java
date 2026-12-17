package gg.modl.minecraft.core.session;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerDisconnectRequest;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.login.PlayerNotificationMapper;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public final class SessionRecorder {
    public static final long PROXY_JOIN_WAIT_SECONDS = 5;
    static final long FIRST_RETRY_MILLIS = 1_000, LONGEST_RETRY_MILLIS = 30_000;
    private static final int UNAUTHENTICATED = 401, REQUEST_TIMEOUT = 408, CONFLICT = 409, TOO_MANY_REQUESTS = 429;

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final CachedProfileRegistry registry;
    private final SyncService syncService;
    private final LoginMessages messages;
    private final PunishmentMessageService punishmentMessages;
    private final PlayerNotificationMapper notificationMapper;
    private final PluginLogger logger;
    private final ScheduledExecutorService retries;

    @Builder
    private SessionRecorder(Platform platform, HttpClientHolder httpClientHolder, CachedProfileRegistry registry,
                            SyncService syncService, LoginMessages messages, PunishmentMessageService punishmentMessages,
                            PlayerNotificationMapper notificationMapper, PluginLogger logger) {
        this.platform = platform;
        this.httpClientHolder = httpClientHolder;
        this.registry = registry;
        this.syncService = syncService;
        this.messages = messages;
        this.punishmentMessages = punishmentMessages;
        this.notificationMapper = notificationMapper;
        this.logger = logger;
        this.retries = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "modl-session-recorder");
            thread.setDaemon(true);
            return thread;
        });
    }

    public CompletableFuture<Void> recordJoin(Joining joining) {
        CompletableFuture<Void> firstAttempt = new CompletableFuture<>();
        attempt(joining, FIRST_RETRY_MILLIS, firstAttempt);
        return firstAttempt;
    }

    public void recordDisconnect(UUID uuid, CachedProfile profile) {
        Futures.ignoreResult(profile.whenSessionStarted(sessionStartedAt -> {
            try {
                Futures.ignoreResult(httpClientHolder.getClient()
                        .playerDisconnect(new PlayerDisconnectRequest(uuid.toString(), sessionStartedAt)), logger);
            } catch (IllegalStateException disconnected) {
                logger.debug("The disconnect of " + uuid + " was not reported: " + disconnected.getMessage());
            }
        }), logger);
    }

    public void shutdown() {
        retries.shutdownNow();
    }

    private void attempt(Joining joining, long retryDelayMillis, CompletableFuture<Void> firstAttempt) {
        if (!stillConnected(joining)) {
            joining.profile.joined(null);
            firstAttempt.complete(null);
            return;
        }
        CompletableFuture<PlayerJoinResponse> sent;
        try {
            sent = httpClientHolder.getClient().playerJoin(joining.request);
        } catch (RuntimeException unavailable) {
            sent = Java8Collections.failedFuture(unavailable);
        }
        Futures.whenComplete(sent, (response, failure) -> {
            try {
                if (failure == null && response != null) applyJoin(joining, response);
                else if (failure != null && rejected(failure)) giveUp(joining, failure);
                else retryLater(joining, retryDelayMillis, failure);
            } finally {
                firstAttempt.complete(null);
            }
        }, logger);
    }

    private boolean stillConnected(Joining joining) {
        return registry.ownedProfile(joining.uuid, joining.connection) == joining.profile;
    }

    private static boolean rejected(Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (!(cause instanceof ApiClientException)) return false;
        int status = ((ApiClientException) cause).getStatusCode();
        return status >= 400 && status < 500 && status != UNAUTHENTICATED && status != REQUEST_TIMEOUT
                && status != CONFLICT && status != TOO_MANY_REQUESTS;
    }

    private void giveUp(Joining joining, Throwable failure) {
        joining.profile.joined(null);
        logger.warning("The panel refused to record the join of " + joining.username + ", so this session is not "
                + "counted: " + failure.getMessage());
    }

    private void retryLater(Joining joining, long retryDelayMillis, @Nullable Throwable failure) {
        logger.debug("The join of " + joining.username + " was not recorded yet, retrying in about " + retryDelayMillis
                + " ms: " + (failure == null ? "no response" : failure.getMessage()));
        long nextDelayMillis = Math.min(retryDelayMillis * 2, LONGEST_RETRY_MILLIS);
        long jitteredMillis = retryDelayMillis / 2 + ThreadLocalRandom.current().nextLong(retryDelayMillis / 2 + 1);
        try {
            Scheduling.after(retries, () -> attempt(joining, nextDelayMillis, new CompletableFuture<Void>()),
                    jitteredMillis, TimeUnit.MILLISECONDS, logger);
        } catch (RejectedExecutionException stopped) {
            logger.debug("The join of " + joining.username + " was dropped because modl is stopping");
        }
    }

    private void applyJoin(Joining joining, PlayerJoinResponse response) {
        joining.profile.joined(response.getSessionStartedAt());
        if (!stillConnected(joining)) return;
        if (response.isRefused()) {
            SimplePunishment ban = response.getActivePunishments().ban();
            ChatText refusal = ban == null ? messages.unverifiable()
                    : punishmentMessages.formatBanMessage(ban, PunishmentMessageContext.LOGIN);
            platform.kick(joining.connection, refusal);
            return;
        }
        joining.profile.replaceMuteIfStill(joining.admittedMute, response.getActivePunishments().mute());
        for (Map<String, Object> data : response.getPendingNotifications()) {
            SyncResponse.PlayerNotification notification = notificationMapper.mapToPlayerNotification(data);
            if (notification != null) joining.profile.addNotification(notification);
        }
        if (!response.getPendingNotifications().isEmpty()) syncService.deliverPendingNotifications(joining.uuid);
    }

    @Value
    public static class Joining {
        UUID uuid;
        String username;
        PlayerConnection connection;
        CachedProfile profile;
        PlayerLoginRequest request;
        @Nullable SimplePunishment admittedMute;
    }
}
