package gg.modl.backend.ai.data;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class AIAnalysisResult {
    String analysis;
    @Nullable
    SuggestedAction suggestedAction;
    Instant createdAt;
    String rawResponse;
    @Nullable
    Double confidence;
    boolean wasAppliedAutomatically;
    @Nullable
    String appliedBy;
    boolean dismissed;
    List<AnalysisQuote> quotes;
    boolean unverified;
    @Nullable
    String punishmentId;

    @Builder(toBuilder = true)
    private AIAnalysisResult(String analysis, @Nullable SuggestedAction suggestedAction, Instant createdAt, String rawResponse,
                             @Nullable Double confidence, boolean wasAppliedAutomatically, @Nullable String appliedBy,
                             boolean dismissed, @Nullable List<AnalysisQuote> quotes, boolean unverified,
                             @Nullable String punishmentId) {
        this.analysis = analysis;
        this.suggestedAction = suggestedAction;
        this.createdAt = createdAt;
        this.rawResponse = rawResponse;
        this.confidence = confidence;
        this.wasAppliedAutomatically = wasAppliedAutomatically;
        this.appliedBy = appliedBy;
        this.dismissed = dismissed;
        this.quotes = quotes == null ? List.of() : List.copyOf(quotes);
        this.unverified = unverified;
        this.punishmentId = punishmentId;
    }

    public boolean hasViolation() {
        return suggestedAction != null;
    }

    public boolean isHandled() {
        return wasAppliedAutomatically || dismissed || appliedBy != null;
    }

    public boolean awaitsAutomatedReview() {
        return wasAppliedAutomatically && !dismissed && punishmentId != null;
    }

    public AIAnalysisResult withAppliedBy(String issuerName) {
        return toBuilder().appliedBy(issuerName).build();
    }

    public AIAnalysisResult appliedAutomaticallyBy(String issuerName) {
        return toBuilder().wasAppliedAutomatically(true).appliedBy(issuerName).build();
    }

    public AIAnalysisResult withPunishment(String punishmentId) {
        return toBuilder().punishmentId(punishmentId).build();
    }

    public AIAnalysisResult asDismissed() {
        return toBuilder().dismissed(true).build();
    }

    @Value
    public static class SuggestedAction {
        int punishmentTypeId;
        String severity;
    }
}
