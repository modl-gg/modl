package gg.modl.backend.ai.data;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record StoredAnalysis(
    String analysis,
    @Nullable StoredAction suggestedAction,
    Instant createdAt,
    String rawResponse,
    @Nullable Double confidence,
    boolean wasAppliedAutomatically,
    @Nullable String appliedBy,
    boolean dismissed,
    @Nullable List<StoredQuote> quotes,
    boolean unverified,
    @Nullable String punishmentId,
    @Nullable List<String> transcribedTracks,
    boolean revised
) {
    public static StoredAnalysis of(AIAnalysisResult result) {
        AIAnalysisResult.SuggestedAction action = result.getSuggestedAction();
        return new StoredAnalysis(
            result.getAnalysis(),
            action == null ? null : new StoredAction(action.getPunishmentTypeId(), action.getSeverity()),
            result.getCreatedAt(),
            result.getRawResponse(),
            result.getConfidence(),
            result.isWasAppliedAutomatically(),
            result.getAppliedBy(),
            result.isDismissed(),
            result.getQuotes().stream().map(StoredQuote::of).toList(),
            result.isUnverified(),
            result.getPunishmentId(),
            result.getTranscribedTracks(),
            result.isRevised());
    }

    public AIAnalysisResult toResult() {
        return AIAnalysisResult.builder()
            .analysis(analysis)
            .suggestedAction(suggestedAction == null
                ? null
                : new AIAnalysisResult.SuggestedAction(suggestedAction.punishmentTypeId(), suggestedAction.severity()))
            .createdAt(createdAt)
            .rawResponse(rawResponse)
            .confidence(confidence)
            .wasAppliedAutomatically(wasAppliedAutomatically)
            .appliedBy(appliedBy)
            .dismissed(dismissed)
            .quotes(quotes == null ? List.of() : quotes.stream().map(StoredQuote::toQuote).flatMap(Optional::stream).toList())
            .unverified(unverified)
            .punishmentId(punishmentId)
            .transcribedTracks(transcribedTracks)
            .revised(revised)
            .build();
    }

    public record StoredAction(int punishmentTypeId, String severity) {
    }

    public record StoredQuote(
        String source,
        @Nullable Integer lineIndex,
        @Nullable String text,
        @Nullable String clipId,
        @Nullable String speakerUuid,
        @Nullable Integer segmentIndex
    ) {
        private static final String CHAT = "chat";
        private static final String VOICE = "voice";

        static StoredQuote of(AnalysisQuote quote) {
            return switch (quote) {
                case AnalysisQuote.ChatQuote chat -> new StoredQuote(CHAT, chat.lineIndex(), chat.text(), null, null, null);
                case AnalysisQuote.VoiceQuote voice ->
                    new StoredQuote(VOICE, null, null, voice.clipId(), voice.speakerUuid(), voice.segmentIndex());
            };
        }

        Optional<AnalysisQuote> toQuote() {
            if (CHAT.equals(source) && lineIndex != null && text != null) {
                return Optional.of(new AnalysisQuote.ChatQuote(lineIndex, text));
            }
            if (VOICE.equals(source) && clipId != null && speakerUuid != null && segmentIndex != null) {
                return Optional.of(new AnalysisQuote.VoiceQuote(clipId, speakerUuid, segmentIndex));
            }
            return Optional.empty();
        }
    }
}
