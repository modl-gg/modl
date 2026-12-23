package gg.modl.backend.livemoderation.repository;

import gg.modl.backend.ai.data.AIAnalysisResult;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AutomodEpisodeRow(
    String id,
    String ticketId,
    String playerId,
    String outcomeTarget,
    EpisodeSource source,
    Instant openedAt,
    List<EpisodeEvidence> evidence,
    @Nullable AIAnalysisResult verdict,
    EpisodeDecision decision,
    @Nullable String decidedBy,
    @Nullable Instant decidedAt,
    @Nullable String punishmentId,
    String fingerprint
) {
    public AutomodEpisodeRow {
        evidence = List.copyOf(evidence);
    }

    public AutomodEpisodeRow withVerdict(@Nullable AIAnalysisResult result) {
        return new AutomodEpisodeRow(id, ticketId, playerId, outcomeTarget, source, openedAt, evidence, result, decision, decidedBy,
            decidedAt, punishmentId, fingerprint);
    }

    public AutomodEpisodeRow withPunishment(@Nullable String punishment) {
        return new AutomodEpisodeRow(id, ticketId, playerId, outcomeTarget, source, openedAt, evidence, verdict, decision, decidedBy,
            decidedAt, punishment, fingerprint);
    }
}
