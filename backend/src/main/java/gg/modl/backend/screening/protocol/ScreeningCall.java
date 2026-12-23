package gg.modl.backend.screening.protocol;

import gg.modl.backend.ai.http.AiHttpRequest;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.ai.protocol.AiJson;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.screening.settings.ScreeningConnection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
public class ScreeningCall {
    static final String PROBE_TEXT = "modl screening test";

    private final AiProviderCall call;

    public ScreeningCall(AiProviderCall call) {
        this.call = call;
    }

    public void probe(ScreeningConnection connection, AiDeadline deadline) throws AiCallFailedException {
        switch (connection.kind()) {
            case MODERATION_API -> requireModeration(moderate(connection, deadline));
            case GUARD_MODEL -> requireGuardAnswer(guard(connection, deadline));
            case NONE -> throw new AiCallFailedException(AiFailureKind.INVALID_REQUEST);
        }
    }

    private JsonNode moderate(ScreeningConnection connection, AiDeadline deadline) throws AiCallFailedException {
        ObjectNode body = AiJson.object();
        body.put("model", connection.model() == null ? "" : connection.model());
        body.putArray("input").add(PROBE_TEXT);
        return call.completion(AiHttpRequest.postJson(AiProviderCall.resolve(connection.baseUrl(), "/moderations"),
            headers(connection), AiJson.write(body), AiHttpRequest.COMPLETION_LIMIT), deadline);
    }

    private JsonNode guard(ScreeningConnection connection, AiDeadline deadline) throws AiCallFailedException {
        ObjectNode body = AiJson.object();
        body.put("model", connection.model() == null ? "" : connection.model());
        body.put("temperature", 0);
        body.put("max_tokens", 32);
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", "Answer with the JSON object {\"ok\": true} and nothing else.");
        messages.addObject().put("role", "user").put("content", PROBE_TEXT);
        return call.completion(AiHttpRequest.postJson(AiProviderCall.resolve(connection.baseUrl(), "/chat/completions"),
            headers(connection), AiJson.write(body), AiHttpRequest.COMPLETION_LIMIT), deadline);
    }

    static void requireModeration(JsonNode response) throws AiCallFailedException {
        JsonNode first = response.path("results").path(0);
        if (!first.path("categories").isObject() || !first.path("category_scores").isObject()) {
            throw new AiCallFailedException(AiFailureKind.INVALID_RESPONSE);
        }
    }

    static void requireGuardAnswer(JsonNode response) throws AiCallFailedException {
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
