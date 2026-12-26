package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.Staff2faService;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;

@Getter
public class CachedProfile {
    private final UUID uuid;
    @Getter(AccessLevel.NONE) private final PlayerConnection connection;
    private final long joinTime = System.currentTimeMillis();

    @Getter(AccessLevel.NONE) private final MuteLedger mutes;

    @Setter private volatile StaffChatService.ChatMode chatMode = StaffChatService.ChatMode.NORMAL;
    @Setter private volatile boolean interceptingNetworkChat;

    @Setter private volatile Staff2faService.@Nullable AuthState authState;
    @Setter private volatile boolean twoFaNotified;

    @Getter(AccessLevel.NONE) private final CompletableFuture<@Nullable Long> sessionStart = new CompletableFuture<>();
    private final List<PendingNotification> pendingNotifications = Collections.synchronizedList(new ArrayList<>());

    public CachedProfile(UUID uuid, PlayerConnection connection, MuteLedger mutes) {
        this.uuid = uuid;
        this.connection = connection;
        this.mutes = mutes;
    }

    public MuteLedger mutes() {
        return mutes;
    }

    public boolean belongsTo(PlayerConnection connection) {
        return this.connection.equals(connection);
    }

    public void joined(@Nullable Long sessionStartedAt) {
        sessionStart.complete(sessionStartedAt);
    }

    public CompletableFuture<Void> whenSessionStarted(Consumer<Long> started) {
        return sessionStart.thenAccept(sessionStartedAt -> {
            if (sessionStartedAt != null) started.accept(sessionStartedAt);
        });
    }

    public long getSessionDuration() {
        return System.currentTimeMillis() - joinTime;
    }

    public void endPunishment(String punishmentId) {
        mutes.end(punishmentId);
    }

    public void changePunishmentExpiry(String punishmentId, @Nullable Long expiration) {
        mutes.changeDuration(punishmentId, expiration);
    }

    public void addNotification(SyncResponse.PlayerNotification notification) {
        pendingNotifications.add(new PendingNotification(notification, System.currentTimeMillis()));
    }

    public boolean removeNotification(String notificationId) {
        return pendingNotifications.removeIf(n -> n.getId().equals(notificationId));
    }

    public void cleanupExpiredNotifications() {
        pendingNotifications.removeIf(PendingNotification::isExpired);
    }

    @Getter
    public static class PendingNotification {
        private static final long NOTIFICATION_EXPIRY_MS = 24 * 60 * 60 * 1000L;

        private final SyncResponse.PlayerNotification notification;
        private final long cachedTime;

        public PendingNotification(SyncResponse.PlayerNotification notification, long cachedTime) {
            this.notification = notification;
            this.cachedTime = cachedTime;
        }

        public String getId() {
            return notification.getId();
        }

        public boolean isExpired() {
            return (System.currentTimeMillis() - cachedTime) > NOTIFICATION_EXPIRY_MS;
        }
    }
}
