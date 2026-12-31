package gg.modl.minecraft.core.session;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerDisconnectRequest;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.minecraft.core.util.TemporaryStatus;
import gg.modl.minecraft.core.util.Throwables;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public final class SessionRecorder {
    public static final long PROXY_JOIN_WAIT_SECONDS = 5;
    static final long FIRST_RETRY_MILLIS = 1_000, LONGEST_RETRY_MILLIS = 30_000;
    private static final int UNAUTHENTICATED = 401, CONFLICT = 409;

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final CachedProfileRegistry registry;
    private final SyncService syncService;
    private final LoginMessages messages;
    private final PunishmentMessageService punishmentMessages;
    private final LiveChatRules liveRules;
    private final ScheduledExecutorService retries;
    private final PluginLogger logger;

    @Builder
    private SessionRecorder(Platform platform, HttpClientHolder httpClientHolder, CachedProfileRegistry registry,
                            SyncService syncService, LoginMessages messages, PunishmentMessageService punishmentMessages,
                            LiveChatRules liveRules, ScheduledExecutorService retries, PluginLogger logger) {
        this.platform = platform;
        this.httpClientHolder = httpClientHolder;
        this.registry = registry;
        this.syncService = syncService;
        this.messages = messages;
        this.punishmentMessages = punishmentMessages;
        this.liveRules = liveRules;
        this.retries = retries;
        this.logger = logger;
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
        for (CachedProfile profile : registry.getAllProfiles()) recordDisconnect(profile.getUuid(), profile);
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
        Throwable cause = Throwables.rootCause(failure);
        if (!(cause instanceof ApiClientException)) return false;
        int status = ((ApiClientException) cause).getStatusCode();
        return status != UNAUTHENTICATED && status != CONFLICT && !TemporaryStatus.isTemporary(status);
    }

    private void giveUp(Joining joining, Throwable failure) {
        joining.profile.joined(null);
        joining.profile.mutes().admit(Collections.<SimplePunishment>emptyList());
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
            platform.kick(joining.connection, punishmentMessages.withAppealCodes(refusal, joining.appealCodes));
            return;
        }
        joining.profile.mutes().reconcile(joining.admittedMutes, response.getActivePunishments().mutes());
        Long firstSeenAt = response.getFirstSeenAt();
        if (firstSeenAt != null) liveRules.joined(joining.uuid, firstSeenAt);
        List<SyncResponse.PlayerNotification> pending = response.getPendingNotifications();
        for (SyncResponse.PlayerNotification notification : pending) joining.profile.addNotification(notification);
        if (!pending.isEmpty()) syncService.deliverPendingNotifications(joining.uuid);
    }

    @Value
    public static class Joining {
        UUID uuid;
        String username;
        PlayerConnection connection;
        CachedProfile profile;
        PlayerLoginRequest request;
        MuteLedger.Snapshot admittedMutes;
        List<WaitingAppealCode> appealCodes;
    }
}
