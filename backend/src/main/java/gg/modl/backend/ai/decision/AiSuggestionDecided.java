package gg.modl.backend.ai.decision;

import gg.modl.backend.log.service.AuditActor;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AiSuggestionDecided(
    @Nullable String ticketId,
    @Nullable String punishmentId,
    AiDecision decision,
    @Nullable String decidedByStaffId,
    @Nullable String decidedByName,
    Instant decidedAt
) {
    public AiSuggestionDecided {
        decidedByName = decidedByStaffId != null ? null : AuditActor.displayNameFor(decidedByName);
    }
}
