package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.http.AiResolvedScope;
import java.net.URI;
import java.util.Optional;

public record RecordedScope(String baseUrl, AiResolvedScope scope) {
    public static RecordedScope of(URI baseUrl, AiResolvedScope scope) {
        return new RecordedScope(baseUrl.toString(), scope);
    }

    public Optional<AiResolvedScope> forUrl(URI url) {
        return baseUrl.equals(url.toString()) ? Optional.of(scope) : Optional.empty();
    }
}
