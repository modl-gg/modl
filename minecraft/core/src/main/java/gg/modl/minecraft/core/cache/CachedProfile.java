package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.Staff2faService;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Getter
public class CachedProfile {
    private final UUID uuid;
    @Getter(AccessLevel.NONE) private final PlayerConnection connection;
    private final long joinTime = System.currentTimeMillis();

    @Getter(AccessLevel.NONE) private final AtomicReference<@Nullable SimplePunishment> mute = new AtomicReference<>();
    @Getter(AccessLevel.NONE) private final AtomicReference<@Nullable SimplePunishment> ban = new AtomicReference<>();
    @Setter private volatile SyncResponse.@Nullable ActiveStaffMember staffMember;

    @Setter private volatile StaffChatService.ChatMode chatMode = StaffChatService.ChatMode.NORMAL;
    @Setter private volatile boolean interceptingNetworkChat;

    @Setter private volatile Staff2faService.@Nullable AuthState authState;
    @Setter private volatile boolean twoFaNotified;

    @Getter(AccessLevel.NONE) private final CompletableFuture<@Nullable Long> sessionStart = new CompletableFuture<>();
    private final List<PendingNotification> pendingNotifications = Collections.synchronizedList(new ArrayList<>());
    private final AtomicLong lastChatMessageTime = new AtomicLong(0L);
    private final CooldownTracker cooldowns = new CooldownTracker();

    public CachedProfile(UUID uuid, PlayerConnection connection) {
        this.uuid = uuid;
        this.connection = connection;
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

    public long getLastChatMessageTime() {
        return lastChatMessageTime.get();
    }

    public boolean compareAndSetLastChatMessageTime(long expect, long update) {
        return lastChatMessageTime.compareAndSet(expect, update);
    }

    public long getSessionDuration() {
        return System.currentTimeMillis() - joinTime;
    }

    public @Nullable SimplePunishment getActiveMute() {
        return mute.get();
    }

    public @Nullable SimplePunishment getActiveBan() {
        return ban.get();
    }

    public void setActiveMute(SimplePunishment punishment) {
        mute.set(punishment);
    }

    public void setActiveBan(SimplePunishment punishment) {
        ban.set(punishment);
    }

    public void clearMute() {
        mute.set(null);
    }

    public void replaceMuteIfStill(@Nullable SimplePunishment expected, @Nullable SimplePunishment replacement) {
        mute.compareAndSet(expected, replacement);
    }

    public void clearBan() {
        ban.set(null);
    }

    public @Nullable SimplePunishment currentMute() {
        return unexpired(mute);
    }

    public @Nullable SimplePunishment currentBan() {
        return unexpired(ban);
    }

    public boolean isMuted() {
        return currentMute() != null;
    }

    public boolean isBanned() {
        return currentBan() != null;
    }

    public void endPunishment(String punishmentId) {
        clearIfMatches(mute, punishmentId);
        clearIfMatches(ban, punishmentId);
    }

    public void changePunishmentDuration(String punishmentId, @Nullable Long duration, long changedAt) {
        Long expiration = duration != null && duration > 0 ? changedAt + duration : null;
        replaceExpirationIfMatches(mute, punishmentId, expiration);
        replaceExpirationIfMatches(ban, punishmentId, expiration);
    }

    private static void replaceExpirationIfMatches(AtomicReference<@Nullable SimplePunishment> slot,
                                                   String punishmentId, @Nullable Long expiration) {
        slot.updateAndGet(cached -> cached != null && punishmentId.equals(cached.getId())
                ? cached.withExpiration(expiration) : cached);
    }

    private static @Nullable SimplePunishment unexpired(AtomicReference<@Nullable SimplePunishment> slot) {
        SimplePunishment cached = slot.get();
        if (cached == null || !cached.isExpired()) return cached;
        slot.compareAndSet(cached, null);
        return null;
    }

    private static void clearIfMatches(AtomicReference<@Nullable SimplePunishment> slot, String punishmentId) {
        SimplePunishment cached = slot.get();
        if (isPunishment(cached, punishmentId)) slot.compareAndSet(cached, null);
    }

    private static boolean isPunishment(@Nullable SimplePunishment cached, String punishmentId) {
        return cached != null && punishmentId.equals(cached.getId());
    }

    public void addNotification(SyncResponse.PlayerNotification notification) {
        pendingNotifications.add(new PendingNotification(
            notification.getId(), notification.getMessage(), notification.getType(),
            notification.getTimestamp(), notification.getData(), System.currentTimeMillis()
        ));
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

        private final String id, message, type;
        private final @Nullable Long timestamp;
        private final Map<String, Object> data;
        private final long cachedTime;

        public PendingNotification(String id, String message, String type, @Nullable Long timestamp,
                                   @Nullable Map<String, Object> data, long cachedTime) {
            this.id = id;
            this.message = message;
            this.type = type;
            this.timestamp = timestamp;
            this.data = data != null ? new HashMap<>(data) : new HashMap<>();
            this.cachedTime = cachedTime;
        }

        public boolean isExpired() {
            return (System.currentTimeMillis() - cachedTime) > NOTIFICATION_EXPIRY_MS;
        }
    }

    public static class CooldownTracker {
        private final Map<String, Use> cooldowns = new ConcurrentHashMap<>();

        public boolean isOnCooldown(String key, long durationMs) {
            return getRemainingMs(key, durationMs) > 0;
        }

        public long getRemainingMs(String key, long durationMs) {
            Use lastUse = cooldowns.get(key);
            return lastUse == null ? 0 : lastUse.remainingMs(System.currentTimeMillis(), durationMs);
        }

        public void set(String key) {
            cooldowns.put(key, new Use(System.currentTimeMillis()));
        }

        public @Nullable CooldownReservation tryAcquire(String key, long durationMs) {
            long now = System.currentTimeMillis();
            Use fresh = new Use(now);
            Use held = cooldowns.compute(key, (ignored, current) ->
                    current != null && current.remainingMs(now, durationMs) > 0 ? current : fresh);
            if (held != fresh) return null;
            return new CooldownReservation(() -> cooldowns.remove(key, fresh));
        }

        private static final class Use {
            private final long at;

            private Use(long at) {
                this.at = at;
            }

            private long remainingMs(long now, long durationMs) {
                return Math.max(0, durationMs - (now - at));
            }
        }
    }

    public static final class CooldownReservation {
        private static final CooldownReservation UNTRACKED = new CooldownReservation(() -> { });

        private final Runnable release;

        private CooldownReservation(Runnable release) {
            this.release = release;
        }

        public static CooldownReservation untracked() {
            return UNTRACKED;
        }

        public void release() {
            release.run();
        }
    }
}
