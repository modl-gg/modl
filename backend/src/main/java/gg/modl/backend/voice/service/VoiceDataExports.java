package gg.modl.backend.voice.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class VoiceDataExports {
    static final Duration LIFETIME = Duration.ofMinutes(10);
    static final int MAX_GRANTS = 256;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Grant> grants = new LinkedHashMap<>();

    public synchronized Grant issue(String playerUuid, Instant now) {
        prune(now);
        while (grants.size() >= MAX_GRANTS) {
            Iterator<String> oldest = grants.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Grant grant = new Grant(token, playerUuid, now.plus(LIFETIME));
        grants.put(token, grant);
        return grant;
    }

    public synchronized Optional<String> playerOf(String token, Instant now) {
        prune(now);
        return Optional.ofNullable(grants.get(token)).map(Grant::playerUuid);
    }

    private void prune(Instant now) {
        grants.values().removeIf(grant -> !grant.expiresAt().isAfter(now));
    }

    public record Grant(String token, String playerUuid, Instant expiresAt) {
    }
}
