package gg.modl.backend.ai.http;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record AiHttpResponse(int status, Map<String, String> headers, String body, @Nullable AiResolvedScope resolvedScope) {
    public AiHttpResponse {
        headers = Map.copyOf(headers);
    }

    public AiHttpResponse(int status, Map<String, String> headers, String body) {
        this(status, headers, body, null);
    }

    public boolean successful() {
        return status >= 200 && status < 300;
    }

    public boolean redirect() {
        return status >= 300 && status < 400;
    }

    public Optional<String> header(String name) {
        return Optional.ofNullable(headers.get(name.toLowerCase(Locale.ROOT)));
    }

    @Override
    public String toString() {
        return "AiHttpResponse[status=" + status + ", bytes=" + body.length() + "]";
    }
}
