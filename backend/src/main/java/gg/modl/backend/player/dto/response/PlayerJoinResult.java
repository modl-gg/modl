package gg.modl.backend.player.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record PlayerJoinResult(
    boolean created,
    List<SimplePunishmentView> activePunishments,
    List<Map<String, Object>> pendingNotifications,
    @Nullable Instant sessionStartedAt
) {
}
