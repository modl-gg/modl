package gg.modl.backend.player.dto.response;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record PlayerJoinResult(
    boolean created,
    List<SimplePunishmentView> activePunishments,
    List<PlayerNotificationView> pendingNotifications,
    @Nullable Instant sessionStartedAt,
    @Nullable Instant firstSeenAt
) {
}
