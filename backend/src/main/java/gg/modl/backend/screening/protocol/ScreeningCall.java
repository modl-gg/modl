package gg.modl.backend.screening.protocol;

import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.screening.settings.ScreeningCatalog;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
public class ScreeningCall {
    static final String PROBE_TEXT = "modl screening test";
    static final String PROBE_ITEM = "probe";
    static final int MODEL_MAX_TOKENS = 2048;
    static final int MODERATION_MAX_INPUTS = 32;
    private static final int INSTRUCTION_TOKENS = 200;
    private final AiProviderCall call;
    private final SharedModelCall sharedModel;

    public ScreeningCall(AiProviderCall call, SharedModelCall sharedModel) {
        this.call = call;
        this.sharedModel = sharedModel;
    }

    public static int maxItemsPerCall(ScreeningKind kind) {
        return switch (kind) {
            case NONE -> 0;
            case MODERATION_API -> MODERATION_MAX_INPUTS;
            case GUARD_MODEL, AI_MODEL -> (MODEL_MAX_TOKENS - ScreeningPrompt.BASE_TOKENS)
                / ScreeningPrompt.tokensPerItem(ScreeningCatalog.categories(kind).size());
        };
    }

    public static long expectedOverheadTokens(ScreeningKind kind, int items) {
        return kind == ScreeningKind.AI_MODEL
            ? INSTRUCTION_TOKENS + (long) items * ScreeningPrompt.tokensPerItem(ScreeningCatalog.categories(kind).size())
            : 0;
    }

    public void probe(ScreeningConnection connection, AiDeadline deadline) throws AiCallFailedException {
        switch (connection.kind()) {
            case MODERATION_API -> moderate(connection, List.of(PROBE_TEXT), deadline);
            case GUARD_MODEL -> guard(connection, Map.of(PROBE_ITEM, List.of(PROBE_TEXT)),
                ScreeningCatalog.categories(connection.kind()), deadline);
            case AI_MODEL -> {
                Optional<AiFailureKind> failure = classify(connection, Map.of(PROBE_ITEM, List.of(PROBE_TEXT)),
                    ScreeningCatalog.categories(connection.kind()), deadline).failure();
                if (failure.isPresent()) {
                    throw new AiCallFailedException(failure.get());
                }
            }
            case NONE -> throw new AiCallFailedException(AiFailureKind.INVALID_REQUEST);
        }
    }

    public List<Map<String, Double>> moderate(ScreeningConnection connection, List<String> inputs, AiDeadline deadline)
        throws AiCallFailedException {
        if (inputs.size() > MODERATION_MAX_INPUTS) {
            throw new AiCallFailedException(AiFailureKind.INVALID_REQUEST);
        }
        ObjectNode body = AiJson.object();
        body.put("model", connection.model() == null ? "" : connection.model());
        ArrayNode input = body.putArray("input");
        inputs.forEach(input::add);
        JsonNode response = call.completion(AiHttpRequest.postJson(AiProviderCall.resolve(connection.baseUrl(), "/moderations"),
            headers(connection), AiJson.write(body), AiHttpRequest.COMPLETION_LIMIT), deadline);
        requireModeration(response);
        JsonNode results = response.path("results");
        if (results.size() != inputs.size()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        List<Map<String, Double>> scores = new ArrayList<>(inputs.size());
        for (JsonNode result : results) {
            scores.add(ScreeningScores.read(result.path("category_scores")));
        }
        if (!scores.isEmpty() && scores.stream().allMatch(Map::isEmpty)) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        return List.copyOf(scores);
    }

    public Map<String, Map<String, Double>> guard(ScreeningConnection connection, Map<String, List<String>> items,
                                                  List<String> categories, AiDeadline deadline) throws AiCallFailedException {
        ScreeningPrompt prompt = ScreeningPrompt.of(requireFitting(items, categories), categories);
        ObjectNode body = AiJson.object();
        body.put("model", connection.model() == null ? "" : connection.model());
        body.put("temperature", 0);
        body.put("max_tokens", prompt.answerTokens());
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", prompt.system());
        messages.addObject().put("role", "user").put("content", prompt.user());
        JsonNode response = call.completion(AiHttpRequest.postJson(AiProviderCall.resolve(connection.baseUrl(), "/chat/completions"),
            headers(connection), AiJson.write(body), AiHttpRequest.COMPLETION_LIMIT), deadline);
        requireGuardAnswer(response);
        Map<String, Map<String, Double>> scored = prompt.scores(AiJson.text(response.path("choices").path(0).path("message"), "content"));
        if (!items.isEmpty() && scored.isEmpty()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
        return scored;
    }

    public Classification classify(ScreeningConnection connection, Map<String, List<String>> items, List<String> categories,
                                   AiDeadline deadline) throws AiCallFailedException {
        AiConnection shared = connection.aiConnection();
        if (shared == null) {
            throw new AiCallFailedException(AiFailureKind.INVALID_REQUEST);
        }
        return sharedModel.classify(shared, ScreeningPrompt.withPropertyNames(requireFitting(items, categories), categories), deadline);
    }

    private static Map<String, List<String>> requireFitting(Map<String, List<String>> items, List<String> categories)
        throws AiCallFailedException {
        if (ScreeningPrompt.BASE_TOKENS + items.size() * ScreeningPrompt.tokensPerItem(categories.size()) > MODEL_MAX_TOKENS) {
            throw new AiCallFailedException(AiFailureKind.INVALID_REQUEST);
        }
        return items;
    }

    private static void requireModeration(JsonNode response) throws AiCallFailedException {
        JsonNode first = response.path("results").path(0);
        if (!first.path("categories").isObject() || !first.path("category_scores").isObject()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
    }

    private static void requireGuardAnswer(JsonNode response) throws AiCallFailedException {
        String content = AiJson.text(response.path("choices").path(0).path("message"), "content");
        if (content == null || content.isBlank()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
    }

    private static Map<String, String> headers(ScreeningConnection connection) {
        Map<String, String> headers = new HashMap<>();
        connection.key().ifPresent(key -> headers.put("Authorization", "Bearer " + key));
        return headers;
    }
}
