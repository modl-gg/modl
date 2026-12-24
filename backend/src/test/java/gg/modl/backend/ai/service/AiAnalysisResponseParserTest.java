package gg.modl.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.VoiceLineEvidence;
import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.AnalysisQuote;
import gg.modl.backend.ai.data.StoredAnalysis;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class AiAnalysisResponseParserTest {
    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final List<String> ALLOWED = List.of("6", "7");
    private static final VoiceSegmentTrust TRUSTED_VOICE = new VoiceSegmentTrust(true, true, true, false, 0.1, false, false);
    private static final ReportEvidence EVIDENCE = new ReportEvidence(List.of(
        new ChatLineEvidence("L1", 0, 0L, "P2", "hello there"),
        new ChatLineEvidence("L2", 2, 0L, "P1", "You are ALL useless  trash"),
        new VoiceLineEvidence("L3", "clip-1", "speaker-1", "line-4", 0L, 900L, "P1", "go away loser", TRUSTED_VOICE)));
    private final AiAnalysisResponseParser parser = new AiAnalysisResponseParser();

    @Test
    void aWellFormedViolationBecomesASuggestion() {
        AIAnalysisResult result = parse(answer("\"Spam.\"", "0.9", "\"6\"", "\"Severe\"")).orElseThrow();

        assertThat(result.getAnalysis()).isEqualTo("Spam.");
        assertThat(result.getConfidence()).isEqualTo(0.9);
        assertThat(result.getSuggestedAction().getPunishmentTypeId()).isEqualTo(6);
        assertThat(result.getSuggestedAction().getSeverity()).isEqualTo("severe");
        assertThat(result.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void anIntegerTypeIdIsAccepted() {
        assertThat(parse(answer("\"x\"", "0.9", "7", "\"lenient\"")).orElseThrow().getSuggestedAction().getPunishmentTypeId())
            .isEqualTo(7);
    }

    @Test
    void noneMeansNoSuggestion() {
        AIAnalysisResult result = parse(answer("\"Fine.\"", "0.2", "\"none\"", "\"none\"")).orElseThrow();

        assertThat(result.getSuggestedAction()).isNull();
        assertThat(result.hasViolation()).isFalse();
    }

    @Test
    void aThinkBlockAndACodeFenceAreStripped() {
        String fenced = "<think>reasoning that is not JSON</think>\n```json\n" + answer("\"x\"", "0.5", "\"6\"", "\"regular\"") + "\n```";

        assertThat(parse(fenced)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Here you go: {\"analysis\":\"x\",\"confidence\":0.9,\"punishmentTypeId\":\"6\",\"severity\":\"severe\"}",
        "{\"analysis\":\"x\",\"confidence\":0.9,\"punishmentTypeId\":\"6\",\"severity\":\"severe\"} trailing",
        "{\"analysis\":\"x\",\"confidence\":0.9,\"punishmentTypeId\":\"6\",\"severity\":\"severe\"} {\"analysis\":\"y\"}",
        "{\"analysis\":\"x\",\"analysis\":\"y\",\"confidence\":0.9,\"punishmentTypeId\":\"6\",\"severity\":\"severe\"}",
        "<think>never closed {\"analysis\":\"x\"}",
        "[]",
        ""
    })
    void anythingButOneJsonObjectIsInvalid(String text) {
        assertThat(parse(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"85", "\"0.9\"", "1.0001", "-0.1", "\"NaN\"", "null"})
    void confidenceMustBeANumberInTheUnitInterval(String confidence) {
        assertThat(parse(answer("\"x\"", confidence, "\"6\"", "\"severe\""))).isEmpty();
    }

    @Test
    void theBoundsOfTheUnitIntervalAreAccepted() {
        assertThat(parse(answer("\"x\"", "0", "\"6\"", "\"severe\""))).isPresent();
        assertThat(parse(answer("\"x\"", "1", "\"6\"", "\"severe\""))).isPresent();
    }

    @Test
    void typesAndSeveritiesAreChecked() {
        assertThat(parse(answer("\"x\"", "0.9", "\"2\"", "\"severe\""))).isEmpty();
        assertThat(parse(answer("\"x\"", "0.9", "\"6\"", "\"none\""))).isEmpty();
        assertThat(parse(answer("\"x\"", "0.9", "\"6\"", "\"extreme\""))).isEmpty();
        assertThat(parse(answer("\"x\"", "0.9", "\"none\"", "\"extreme\""))).isEmpty();
        assertThat(parse("{\"analysis\":\"x\",\"confidence\":0.9,\"punishmentTypeId\":\"6\"}")).isEmpty();
    }

    @Test
    void theAnalysisIsSanitisedAndCapped() {
        String dirty = "\"\\u00a7cRed &lbold\\u202e reversed\\u0007\\n\\n  spaced " + "a".repeat(600) + "\"";

        String analysis = parse(answer(dirty, "0.9", "\"6\"", "\"severe\"")).orElseThrow().getAnalysis();

        assertThat(analysis).startsWith("Red bold reversed spaced a").doesNotContain("§", "\u202e", "\u0007", "\n", "  ");
        assertThat(analysis.codePointCount(0, analysis.length())).isEqualTo(AiAnalysisResponseParser.MAX_ANALYSIS_CODE_POINTS);
        assertThat(parse(answer("\"\\u00a7c \"", "0.9", "\"6\"", "\"severe\""))).isEmpty();
    }

    @Test
    void aQuoteOfAnEvidenceLineIsKeptAsAReferenceWithItsText() {
        ModerationVerdict verdict = verdict(quoted("{\"ref\":\"L2\",\"text\":\"useless trash\"}")).orElseThrow();

        assertThat(verdict.result().getQuotes()).containsExactly(new AnalysisQuote.ChatQuote(2, "useless trash"));
        assertThat(verdict.result().isUnverified()).isFalse();
        assertThat(verdict.quotesSubjectChat()).isTrue();
    }

    @Test
    void aSingleInvalidQuoteIsDroppedAloneAndTheVerdictStays() {
        ModerationVerdict verdict = verdict(quoted(
            "{\"ref\":\"L9\",\"text\":\"useless trash\"}",
            "{\"ref\":\"L1\",\"text\":\"useless trash\"}",
            "{\"ref\":\"L2\",\"text\":\"all useless\"}")).orElseThrow();

        assertThat(verdict.result().getQuotes()).containsExactly(new AnalysisQuote.ChatQuote(2, "all useless"));
        assertThat(verdict.result().isUnverified()).isFalse();
    }

    @Test
    void aViolationWithoutAValidQuoteIsStoredAsUnverified() {
        AIAnalysisResult result = verdict(quoted("{\"ref\":\"L2\",\"text\":\"something never said\"}")).orElseThrow().result();

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getQuotes()).isEmpty();
        assertThat(result.isUnverified()).isTrue();
        assertThat(parse(answer("\"x\"", "0.9", "\"6\"", "\"severe\"")).orElseThrow().isUnverified()).isTrue();
    }

    @Test
    void noActionIsNeverUnverifiedAndKeepsNoQuotes() {
        String answer = "{\"analysis\":\"Fine.\",\"confidence\":0.2,\"punishmentTypeId\":\"none\",\"severity\":\"none\","
            + "\"quotes\":[{\"ref\":\"L2\",\"text\":\"trash\"}]}";

        AIAnalysisResult result = parse(answer).orElseThrow();

        assertThat(result.isUnverified()).isFalse();
        assertThat(result.getQuotes()).isEmpty();
    }

    @Test
    void aTooShortPartialQuoteDoesNotCount() {
        assertThat(verdict(quoted("{\"ref\":\"L2\",\"text\":\"a\"}")).orElseThrow().result().isUnverified()).isTrue();
    }

    @Test
    void aViolationQuotingOnlyAnotherSpeakerKeepsTheQuoteButIsUnverified() {
        ModerationVerdict verdict = verdict(quoted("{\"ref\":\"L1\",\"text\":\"hello there\"}")).orElseThrow();

        assertThat(verdict.result().getQuotes()).containsExactly(new AnalysisQuote.ChatQuote(0, "hello there"));
        assertThat(verdict.result().isUnverified()).isTrue();
    }

    @Test
    void aPartialQuoteMustCoverWholeWords() {
        assertThat(verdict(quoted("{\"ref\":\"L2\",\"text\":\"seless tra\"}")).orElseThrow().result().isUnverified()).isTrue();
        assertThat(verdict(quoted("{\"ref\":\"L2\",\"text\":\"all useless\"}")).orElseThrow().result().isUnverified()).isFalse();
    }

    @Test
    void aVoiceQuoteIsStoredAsAReferenceOnly() {
        ModerationVerdict verdict = verdict(quoted("{\"ref\":\"L3\",\"text\":\"go away loser\"}")).orElseThrow();

        assertThat(verdict.result().getQuotes()).containsExactly(new AnalysisQuote.VoiceQuote("clip-1", "speaker-1", "line-4"));
        assertThat(verdict.quotesActionGradeSubjectVoice()).isTrue();
        assertThat(verdict.quotesSubjectChat()).isFalse();
    }

    @Test
    void theStoredAnalysisNeverHoldsTheWordsOfAVoiceLine() {
        AIAnalysisResult result = verdict(quoted(
            "{\"ref\":\"L3\",\"text\":\"go away loser\"}",
            "{\"ref\":\"L2\",\"text\":\"useless trash\"}")).orElseThrow().result();

        String stored = JsonMapper.shared().writeValueAsString(StoredAnalysis.of(result));

        assertThat(result.getRawResponse()).isNull();
        assertThat(stored).contains("line-4", "useless trash").doesNotContain("go away loser", "loser");
    }

    @Test
    void anAnalysisStoredWithTheModelAnswerIsStillReadable() {
        AIAnalysisResult old = parse(answer("\"Spam.\"", "0.9", "\"6\"", "\"severe\"")).orElseThrow().toBuilder()
            .rawResponse("{\"analysis\":\"Spam.\"}").build();
        String stored = JsonMapper.shared().writeValueAsString(StoredAnalysis.of(old));

        assertThat(JsonMapper.shared().readValue(stored, StoredAnalysis.class).toResult()).isEqualTo(old);
    }

    @Test
    void malformedQuotesAreIgnoredAndRepeatedRefsCountOnce() {
        ModerationVerdict verdict = verdict(quoted(
            "\"L2\"",
            "{\"ref\":2,\"text\":\"trash\"}",
            "{\"ref\":\"L2\",\"text\":\"useless\"}",
            "{\"ref\":\"L2\",\"text\":\"trash\"}")).orElseThrow();

        assertThat(verdict.result().getQuotes()).containsExactly(new AnalysisQuote.ChatQuote(2, "useless"));
    }

    @Test
    void episodeVerdictsAreMatchedToTheirEpisodesAndQuoteOnlyTheirOwnLines() {
        ReportEvidence other = new ReportEvidence(List.of(new ChatLineEvidence("L1", 0, 0L, "P1", "nice game")));
        String text = "{\"verdicts\":["
            + episode("E1", "\"6\"", "\"severe\"", "[{\"ref\":\"L2\",\"text\":\"useless trash\"}]") + ","
            + episode("E2", "\"none\"", "\"none\"", "[]") + ","
            + episode("E9", "\"6\"", "\"severe\"", "[]") + ","
            + episode("E1", "\"7\"", "\"lenient\"", "[]")
            + "]}";

        Map<String, ModerationVerdict> verdicts = parser.parseEpisodes(text, ALLOWED, Map.of("E1", EVIDENCE, "E2", other), NOW);

        assertThat(verdicts).containsOnlyKeys("E1", "E2");
        assertThat(verdicts.get("E1").result().getSuggestedAction().getPunishmentTypeId()).isEqualTo(6);
        assertThat(verdicts.get("E1").quotedLines()).extracting(line -> line.ref()).containsExactly("L2");
        assertThat(verdicts.get("E2").result().hasViolation()).isFalse();
    }

    @Test
    void anAnswerWithoutAVerdictListHasNoEpisodeVerdicts() {
        assertThat(parser.parseEpisodes(answer("\"x\"", "0.9", "\"6\"", "\"severe\""), ALLOWED, Map.of("E1", EVIDENCE), NOW))
            .isEmpty();
    }

    private static String episode(String id, String typeId, String severity, String quotes) {
        return "{\"episode\":\"" + id + "\",\"analysis\":\"x\",\"confidence\":0.9,\"punishmentTypeId\":" + typeId
            + ",\"severity\":" + severity + ",\"quotes\":" + quotes + "}";
    }

    private Optional<AIAnalysisResult> parse(String text) {
        return verdict(text).map(ModerationVerdict::result);
    }

    private Optional<ModerationVerdict> verdict(String text) {
        return parser.parse(text, ALLOWED, EVIDENCE, NOW);
    }

    private static String quoted(String... quotes) {
        return "{\"analysis\":\"Abuse.\",\"confidence\":0.95,\"punishmentTypeId\":\"6\",\"severity\":\"regular\",\"quotes\":["
            + String.join(",", quotes) + "]}";
    }

    private static String answer(String analysis, String confidence, String typeId, String severity) {
        return "{\"analysis\":" + analysis + ",\"confidence\":" + confidence + ",\"punishmentTypeId\":" + typeId
            + ",\"severity\":" + severity + "}";
    }
}
