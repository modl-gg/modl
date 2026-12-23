package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class VoiceCaptureRequests {
    static final Duration OPEN_FOR = Duration.ofMinutes(10);
    static final int MAX_OPEN = 4_096;

    private final Clock clock;
    private final Map<String, Open> open = new LinkedHashMap<>();

    public VoiceCaptureRequests(Clock clock) {
        this.clock = clock;
    }

    public synchronized void register(VoiceCaptureGrant grant) {
        Instant now = clock.instant();
        forgetExpired(now);
        if (open.size() >= MAX_OPEN) {
            Iterator<String> oldest = open.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        open.put(grant.requestId(), new Open(grant, now.plus(OPEN_FOR)));
    }

    public synchronized Optional<VoiceCaptureGrant> consume(String requestId, String serverName, String targetUuid) {
        Instant now = clock.instant();
        forgetExpired(now);
        Open entry = open.get(requestId);
        if (entry == null || !matches(entry.grant(), serverName, targetUuid)) {
            return Optional.empty();
        }
        open.remove(requestId);
        return Optional.of(entry.grant());
    }

    private static boolean matches(VoiceCaptureGrant grant, String serverName, String targetUuid) {
        return grant.serverName().toLowerCase(Locale.ROOT).equals(serverName.toLowerCase(Locale.ROOT))
            && UuidUtils.normalize(grant.targetUuid()).equals(UuidUtils.normalize(targetUuid));
    }

    private void forgetExpired(Instant now) {
        open.values().removeIf(entry -> !entry.expiresAt().isAfter(now));
    }

    private record Open(VoiceCaptureGrant grant, Instant expiresAt) {
    }
}
