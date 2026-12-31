package gg.modl.backend.player.dto.response;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record LoginCheckResult(
    List<SimplePunishmentView> activePunishments,
    List<PendingStatWipeView> pendingStatWipes,
    @Nullable Instant firstSeen,
    List<AppealCode> appealCodes
) {
}
