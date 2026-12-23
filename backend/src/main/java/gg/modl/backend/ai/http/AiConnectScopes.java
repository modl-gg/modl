package gg.modl.backend.ai.http;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class AiConnectScopes {
    private static final int CAPACITY = 256;

    private final Cache<String, AiResolvedScope> latest = Caches.newBuilder().maximumSize(CAPACITY).build();

    public void record(URI target, AiResolvedScope scope) {
        latest.put(origin(target), scope);
    }

    public Optional<AiResolvedScope> latest(URI target) {
        return Optional.ofNullable(latest.getIfPresent(origin(target)));
    }

    static String origin(URI target) {
        String scheme = target.getScheme() == null ? "" : target.getScheme().toLowerCase(Locale.ROOT);
        String host = target.getHost() == null ? "" : target.getHost().toLowerCase(Locale.ROOT);
        int port = target.getPort() != -1 ? target.getPort() : "http".equals(scheme) ? 80 : 443;
        return scheme + "://" + host + ":" + port;
    }
}
