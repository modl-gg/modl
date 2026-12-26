package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record EpisodeDraft(
    String playerId,
    String minecraftUuid,
    String username,
    String outcomeTarget,
    EpisodeSource source,
    List<EpisodeEvidence> evidence,
    @Nullable AIAnalysisResult verdict,
    String fingerprint,
    @Nullable AutomatedMute act
) {
    public EpisodeDraft {
        evidence = List.copyOf(evidence);
    }

    public EpisodeDraft withoutAction() {
        return new EpisodeDraft(playerId, minecraftUuid, username, outcomeTarget, source, evidence, verdict, fingerprint, null);
    }

    public record AutomatedMute(int typeOrdinal, String severity, int minutes, String reason, Instant offenceAt) {
        AutomatedMute atMost(int allowedMinutes) {
            return new AutomatedMute(typeOrdinal, severity, Math.min(minutes, allowedMinutes), reason, offenceAt);
        }
    }
}
