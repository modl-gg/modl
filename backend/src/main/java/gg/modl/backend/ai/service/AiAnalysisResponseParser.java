package gg.modl.backend.ai.service;

import gg.modl.backend.ai.analysis.EvidenceLine;
import gg.modl.backend.ai.analysis.EvidenceText;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.AnalysisQuote;
import gg.modl.backend.ai.prompt.ModerationSchema;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AiAnalysisResponseParser {
    static final int MAX_ANALYSIS_CODE_POINTS = 500;
    static final int MAX_QUOTE_CODE_POINTS = 500;
    static final int MAX_QUOTES = 8;
    static final int MAX_RAW_RESPONSE = 8192;

    private static final JsonMapper STRICT = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();
    private static final String THINK_OPEN = "<think>";
    private static final String THINK_CLOSE = "</think>";
    private static final String FENCE = "```";

    public Optional<ModerationVerdict> parse(String text, Collection<String> allowedTypeIds, ReportEvidence evidence, Instant now) {
        return rootObject(text).flatMap(root -> verdictOf(root, allowedTypeIds, evidence, now));
    }

    public Map<String, ModerationVerdict> parseEpisodes(String text, Collection<String> allowedTypeIds,
                                                        Map<String, ReportEvidence> episodes, Instant now) {
        Optional<JsonNode> root = rootObject(text);
        Map<String, ModerationVerdict> verdicts = new LinkedHashMap<>();
        JsonNode entries = root.map(node -> node.path(ModerationSchema.VERDICTS)).orElse(null);
        if (entries == null || !entries.isArray()) {
            return verdicts;
        }
        for (JsonNode entry : entries.values()) {
            JsonNode episode = entry.path(ModerationSchema.EPISODE);
            if (!entry.isObject() || !episode.isString()) {
                continue;
            }
            String episodeId = episode.stringValue();
            ReportEvidence evidence = episodes.get(episodeId);
            if (evidence == null || verdicts.containsKey(episodeId)) {
                continue;
            }
            verdictOf(entry, allowedTypeIds, evidence, now).ifPresent(verdict -> verdicts.put(episodeId, verdict));
        }
        return verdicts;
    }

    private static Optional<JsonNode> rootObject(String text) {
        Optional<String> json = unwrapped(text);
        if (json.isEmpty()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = STRICT.readTree(json.get());
        } catch (JacksonException malformed) {
            return Optional.empty();
        }
        return root != null && root.isObject() ? Optional.of(root) : Optional.empty();
    }

    private static Optional<ModerationVerdict> verdictOf(JsonNode root, Collection<String> allowedTypeIds, ReportEvidence evidence,
                                                         Instant now) {
        String analysis = sanitisedAnalysis(root.path("analysis"));
        Double confidence = confidence(root.path("confidence"));
        String typeId = typeId(root.path("punishmentTypeId"));
        String severity = severity(root.path("severity"));
        if (analysis == null || confidence == null || typeId == null || severity == null) {
            return Optional.empty();
        }
        boolean noAction = ModerationSchema.NONE.equals(typeId);
        if (!noAction && (ModerationSchema.NONE.equals(severity) || !allowedTypeIds.contains(typeId))) {
            return Optional.empty();
        }
        AIAnalysisResult.SuggestedAction suggestion = noAction ? null
            : new AIAnalysisResult.SuggestedAction(Integer.parseInt(typeId), severity);
        Map<String, Quoted> quoted = noAction ? Map.of() : validQuotes(root.path(ModerationSchema.QUOTES), evidence);
        List<EvidenceLine> quotedLines = quoted.values().stream().map(Quoted::line).toList();
        AIAnalysisResult result = AIAnalysisResult.builder()
            .analysis(analysis)
            .suggestedAction(suggestion)
            .createdAt(now)
            .rawResponse(capped(STRICT.writeValueAsString(root)))
            .confidence(confidence)
            .quotes(quoted.values().stream().map(Quoted::quote).toList())
            .unverified(!noAction && quotedLines.stream().noneMatch(EvidenceLine::bySubject))
            .build();
        return Optional.of(new ModerationVerdict(result, quotedLines, evidence));
    }

    private static Map<String, Quoted> validQuotes(JsonNode quotes, ReportEvidence evidence) {
        Map<String, Quoted> valid = new LinkedHashMap<>();
        if (!quotes.isArray()) {
            return valid;
        }
        for (JsonNode entry : quotes.values()) {
            if (valid.size() >= MAX_QUOTES) {
                break;
            }
            JsonNode ref = entry.path(ModerationSchema.QUOTE_REF);
            JsonNode quotedText = entry.path(ModerationSchema.QUOTE_TEXT);
            if (!ref.isString() || !quotedText.isString() || valid.containsKey(ref.stringValue())) {
                continue;
            }
            evidence.line(ref.stringValue())
                .filter(line -> EvidenceText.quotes(line.text(), quotedText.stringValue()))
                .ifPresent(line -> valid.put(line.ref(), new Quoted(line,
                    line.quote(EvidenceText.capped(EvidenceText.displayable(quotedText.stringValue()), MAX_QUOTE_CODE_POINTS)))));
        }
        return valid;
    }

    private static Optional<String> unwrapped(String text) {
        String remaining = text.strip();
        if (remaining.startsWith(THINK_OPEN)) {
            int close = remaining.indexOf(THINK_CLOSE);
            if (close < 0) {
                return Optional.empty();
            }
            remaining = remaining.substring(close + THINK_CLOSE.length()).strip();
        }
        if (remaining.startsWith(FENCE)) {
            int firstLineEnd = remaining.indexOf('\n');
            if (firstLineEnd < 0 || !remaining.endsWith(FENCE) || remaining.length() < firstLineEnd + FENCE.length()) {
                return Optional.empty();
            }
            remaining = remaining.substring(firstLineEnd + 1, remaining.length() - FENCE.length()).strip();
        }
        return remaining.isEmpty() ? Optional.empty() : Optional.of(remaining);
    }

    @Nullable
    private static String sanitisedAnalysis(JsonNode node) {
        if (!node.isString()) {
            return null;
        }
        String cleaned = EvidenceText.displayable(node.stringValue());
        return cleaned.isEmpty() ? null : EvidenceText.capped(cleaned, MAX_ANALYSIS_CODE_POINTS);
    }

    @Nullable
    private static Double confidence(JsonNode node) {
        if (!node.isNumber()) {
            return null;
        }
        double value = node.doubleValue();
        return Double.isFinite(value) && value >= 0.0 && value <= 1.0 ? value : null;
    }

    @Nullable
    private static String typeId(JsonNode node) {
        if (node.isString()) {
            String value = node.stringValue().strip();
            if (value.equalsIgnoreCase(ModerationSchema.NONE)) {
                return ModerationSchema.NONE;
            }
            return value.matches("\\d{1,9}") ? String.valueOf(Integer.parseInt(value)) : null;
        }
        if (node.isIntegralNumber() && node.canConvertToInt() && node.intValue() >= 0) {
            return String.valueOf(node.intValue());
        }
        return null;
    }

    @Nullable
    private static String severity(JsonNode node) {
        if (!node.isString()) {
            return null;
        }
        String value = node.stringValue().strip().toLowerCase(Locale.ROOT);
        return ModerationSchema.SEVERITIES.contains(value) ? value : null;
    }

    private static String capped(String raw) {
        return raw.length() <= MAX_RAW_RESPONSE ? raw : raw.substring(0, MAX_RAW_RESPONSE);
    }

    private record Quoted(EvidenceLine line, AnalysisQuote quote) {
    }
}
