package gg.modl.backend.player.dto.response;

import java.util.List;

public record LoginCheckResult(
    List<SimplePunishmentView> activePunishments,
    List<PendingStatWipeView> pendingStatWipes,
    boolean voiceExempt
) {
}
