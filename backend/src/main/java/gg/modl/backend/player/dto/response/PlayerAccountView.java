package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import gg.modl.backend.player.notification.PlayerNotificationView;
import gg.modl.backend.punishment.dto.response.PunishmentView;

public record PlayerAccountView(
    @Nullable String id,
    String minecraftUuid,
    List<Username> usernames,
    List<PlayerNoteView> notes,
    List<Address> ipAddresses,
    List<PunishmentView> punishments,
    @Nullable Map<String, Object> data,
    @Nullable Integer punishmentCount,
    @Nullable Integer noteCount
) {
    public static PlayerAccountView unknown(String minecraftUuid, String username) {
        return new PlayerAccountView(null, minecraftUuid, List.of(new Username(username, null)), List.of(), List.of(),
            List.of(), Map.of(), null, null);
    }

    @JsonProperty("pendingNotifications")
    public List<PlayerNotificationView> retiredPendingNotifications() {
        return List.of();
    }

    public record Username(String username, @Nullable Instant date) {
    }

    public record Address(
        @Nullable String country,
        @Nullable String region,
        @Nullable String asn,
        boolean proxy,
        boolean hosting,
        @Nullable Instant firstLogin,
        List<Instant> logins,
        @Nullable Instant lastLogin,
        long loginCount
    ) {
    }
}
