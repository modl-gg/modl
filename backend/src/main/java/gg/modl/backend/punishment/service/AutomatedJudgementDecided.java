package gg.modl.backend.punishment.service;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AutomatedJudgementDecided(
    String punishmentId,
    @Nullable String ticketId,
    JudgementOutcome outcome,
    @Nullable String decidedByStaffId,
    @Nullable String decidedByName,
    Instant decidedAt
) {
}
