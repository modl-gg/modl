package gg.modl.backend.ai.data;

import java.time.Instant;
import java.util.List;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
public class AIAnalysisResult {
    private final String analysis;
    @Nullable
    private final SuggestedAction suggestedAction;
    private final Instant createdAt;
    private final String rawResponse;
    @Nullable
    private Double confidence;
    private boolean wasAppliedAutomatically;
    @Nullable
    private String appliedBy;
    private boolean dismissed = false;
    private List<AnalysisQuote> quotes = List.of();
    private boolean unverified;
    @Nullable
    private String punishmentId;

    public boolean hasViolation() {
        return suggestedAction != null;
    }

    public void setQuotes(List<AnalysisQuote> quotes) {
        this.quotes = List.copyOf(quotes);
    }

    public boolean isHandled() {
        return wasAppliedAutomatically || dismissed || appliedBy != null;
    }

    public boolean awaitsAutomatedReview() {
        return wasAppliedAutomatically && !dismissed && punishmentId != null;
    }

    public AIAnalysisResult copy() {
        AIAnalysisResult copy = new AIAnalysisResult(analysis, suggestedAction, createdAt, rawResponse);
        copy.setConfidence(confidence);
        copy.setWasAppliedAutomatically(wasAppliedAutomatically);
        copy.setAppliedBy(appliedBy);
        copy.setDismissed(dismissed);
        copy.setQuotes(quotes);
        copy.setUnverified(unverified);
        copy.setPunishmentId(punishmentId);
        return copy;
    }

    @Data
    public static class SuggestedAction {
        private final int punishmentTypeId;
        private final String severity;
    }
}
