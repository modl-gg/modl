package gg.modl.backend.player.dto.response;

import java.util.List;
import java.util.Map;

public record LoginCheckResult(
    List<SimplePunishmentView> activePunishments,
    List<Map<String, Object>> pendingStatWipes
) {
}
