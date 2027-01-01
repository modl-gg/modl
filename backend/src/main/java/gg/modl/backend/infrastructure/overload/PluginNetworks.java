package gg.modl.backend.infrastructure.overload;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class PluginNetworks {
    private static final int MAX_REMEMBERED = 1_000;
    private static final Duration REMEMBERED_FOR = Duration.ofDays(1);

    private final Cache<String, Boolean> networks = Caches.newBuilder()
        .maximumSize(MAX_REMEMBERED)
        .expireAfterWrite(REMEMBERED_FOR)
        .build();

    void remember(String address) {
        networks.put(ClientNetworks.keyOf(address), true);
    }

    boolean contains(String address) {
        return networks.getIfPresent(ClientNetworks.keyOf(address)) != null;
    }
}
