package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record PlayerAccountView(
    @Nullable String id,
    String minecraftUuid,
    List<Username> usernames,
    List<PlayerNoteView> notes,
    List<Address> ipAddresses,
    List<PunishmentView> punishments,
    List<PlayerNotificationView> pendingNotifications,
    @Nullable Map<String, Object> data,
    @Nullable Integer punishmentCount,
    @Nullable Integer noteCount
) {
    public static PlayerAccountView unknown(String minecraftUuid, String username) {
        return new PlayerAccountView(null, minecraftUuid, List.of(new Username(username, null)), List.of(), List.of(),
            List.of(), List.of(), Map.of(), null, null);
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
