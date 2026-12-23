package gg.modl.backend.ai.http;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record AiHttpRequest(
    String method,
    URI uri,
    Map<String, String> headers,
    @Nullable AiRequestBody body,
    int responseLimit,
    @Nullable Duration responseTimeout
) {
    public static final int COMPLETION_LIMIT = 1024 * 1024;
    public static final int MODEL_PAGE_LIMIT = 4 * 1024 * 1024;

    public AiHttpRequest {
        headers = Map.copyOf(headers);
    }

    public static AiHttpRequest get(URI uri, Map<String, String> headers, int responseLimit) {
        return new AiHttpRequest("GET", uri, headers, null, responseLimit, null);
    }

    public static AiHttpRequest postJson(URI uri, Map<String, String> headers, String body, int responseLimit) {
        return new AiHttpRequest("POST", uri, headers, new AiRequestBody.JsonBody(body), responseLimit, null);
    }

    public static AiHttpRequest post(URI uri, Map<String, String> headers, AiRequestBody body, int responseLimit,
                                     Duration responseTimeout) {
        return new AiHttpRequest("POST", uri, headers, body, responseLimit, responseTimeout);
    }

    @Override
    public String toString() {
        return "AiHttpRequest[" + method + " " + uri + "]";
    }
}
