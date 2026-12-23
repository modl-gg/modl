package gg.modl.backend.ai.decision;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AiSuggestionDecided(
    @Nullable String ticketId,
    @Nullable String punishmentId,
    AiDecision decision,
    String decidedBy,
    Instant decidedAt
) {
}
