package gg.modl.backend.ai.prompt;

import gg.modl.backend.ai.model.AiOutputSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModerationSchema {
    public static final String NAME = "report_moderation";
    public static final String EPISODES_NAME = "episode_moderation";
    public static final String VERDICTS = "verdicts";
    public static final String EPISODE = "episode";
    public static final String NONE = "none";
    public static final List<String> SEVERITIES = List.of(NONE, "lenient", "regular", "severe");
    public static final String QUOTES = "quotes";
    public static final String QUOTE_REF = "ref";
    public static final String QUOTE_TEXT = "text";
    public static final List<String> FIELDS = List.of("analysis", "confidence", "punishmentTypeId", "severity", QUOTES);
    private static final List<String> QUOTE_FIELDS = List.of(QUOTE_REF, QUOTE_TEXT);

    private ModerationSchema() {
    }

    public static AiOutputSchema forTypes(List<String> sortedTypeIds) {
        return new AiOutputSchema(NAME, object(FIELDS, verdictProperties(sortedTypeIds)));
    }

    public static AiOutputSchema forEpisodes(List<String> sortedTypeIds, List<String> episodeIds) {
        Map<String, Object> properties = new LinkedHashMap<>();
        Map<String, Object> episode = property("string", "The id of the episode this verdict is for.");
        episode.put("enum", List.copyOf(episodeIds));
        properties.put(EPISODE, episode);
        properties.putAll(verdictProperties(sortedTypeIds));
        List<String> required = new ArrayList<>();
        required.add(EPISODE);
        required.addAll(FIELDS);
        Map<String, Object> verdicts = property("array", "One verdict for each episode.");
        verdicts.put("items", object(required, properties));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put(VERDICTS, verdicts);
        return new AiOutputSchema(EPISODES_NAME, object(List.of(VERDICTS), root));
    }

    private static Map<String, Object> verdictProperties(List<String> sortedTypeIds) {
        List<String> typeIds = new ArrayList<>(sortedTypeIds);
        typeIds.add(NONE);
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("analysis", property("string", "A brief explanation, at most two sentences."));
        properties.put("confidence", property("number", "Confidence in the verdict, from 0.0 to 1.0."));
        Map<String, Object> type = property("string", "A rule ID, or none when no action is needed.");
        type.put("enum", List.copyOf(typeIds));
        properties.put("punishmentTypeId", type);
        Map<String, Object> severity = new LinkedHashMap<>();
        severity.put("type", "string");
        severity.put("enum", SEVERITIES);
        properties.put("severity", severity);
        properties.put(QUOTES, quotes());
        return properties;
    }

    private static Map<String, Object> quotes() {
        Map<String, Object> quoteProperties = new LinkedHashMap<>();
        quoteProperties.put(QUOTE_REF, property("string", "The ref of the evidence line."));
        quoteProperties.put(QUOTE_TEXT, property("string", "The words quoted exactly from that line."));
        Map<String, Object> quotes = property("array", "The evidence lines that show the violation, empty when no action is needed.");
        quotes.put("items", object(QUOTE_FIELDS, quoteProperties));
        return quotes;
    }

    private static Map<String, Object> object(List<String> required, Map<String, Object> properties) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("required", required);
        schema.put("properties", properties);
        return schema;
    }

    private static Map<String, Object> property(String type, String description) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", type);
        property.put("description", description);
        return property;
    }
}
