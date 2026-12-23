package gg.modl.backend.player.dto.response;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record LoginCheckResult(
    List<SimplePunishmentView> activePunishments,
    List<PendingStatWipeView> pendingStatWipes,
    boolean voiceExempt,
    @Nullable Instant firstSeen
) {
    public LoginCheckResult(List<SimplePunishmentView> activePunishments, List<PendingStatWipeView> pendingStatWipes) {
        this(activePunishments, pendingStatWipes, false, null);
    }
}
