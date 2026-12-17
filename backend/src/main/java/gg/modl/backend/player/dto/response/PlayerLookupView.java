package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;

public record PlayerLookupView(
    String minecraftUuid,
    @Nullable String currentUsername,
    List<String> previousUsernames,
    @Nullable Instant firstSeen,
    @Nullable Instant lastSeen,
    @JsonProperty("isOnline") boolean isOnline,
    PunishmentStats punishmentStats,
    List<RecentPunishment> recentPunishments,
    List<RecentTicket> recentTickets,
    @Nullable String profileUrl
) {
    public static PlayerLookupView unknown(String minecraftUuid, String username) {
        return new PlayerLookupView(minecraftUuid, username, List.of(), null, null, false, PunishmentStats.NONE,
            List.of(), List.of(), null);
    }

    public record PunishmentStats(
        int totalPunishments,
        int activePunishments,
        int bans,
        int mutes,
        int kicks,
        int warnings
    ) {
        public static final PunishmentStats NONE = new PunishmentStats(0, 0, 0, 0, 0, 0);
    }

    public record RecentPunishment(
        String id,
        @Nullable String type,
        String issuer,
        @Nullable Instant issuedAt,
        @Nullable Instant expiresAt,
        @JsonProperty("isActive") boolean isActive
    ) {
    }

    public record RecentTicket(
        String id,
        @Nullable String title,
        @Nullable String category,
        @Nullable String status,
        @Nullable Instant createdAt,
        @Nullable Instant lastUpdated
    ) {
    }
}
