package gg.modl.backend.ai.usage;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class AiReporterLimiter {
    private static final int CAPACITY = 50_000;
    private static final Duration WINDOW = Duration.ofHours(1);
    private static final String UNKNOWN_REPORTER = "";

    private final Cache<String, Map<String, Instant>> recent = Caches.newBuilder()
        .maximumSize(CAPACITY)
        .expireAfterAccess(WINDOW)
        .build();

    public boolean tryAcquire(@Nullable String reporterUuid, String ticketId, int perHour, Instant now) {
        Map<String, Instant> analysed = recent.get(normalised(reporterUuid), ignored -> new HashMap<>());
        synchronized (analysed) {
            Instant windowStart = now.minus(WINDOW);
            analysed.values().removeIf(at -> !at.isAfter(windowStart));
            if (analysed.containsKey(ticketId)) {
                return true;
            }
            if (analysed.size() >= perHour) {
                return false;
            }
            analysed.put(ticketId, now);
            return true;
        }
    }

    static String normalised(@Nullable String reporterUuid) {
        if (reporterUuid == null || reporterUuid.isBlank()) {
            return UNKNOWN_REPORTER;
        }
        return reporterUuid.trim().toLowerCase(Locale.ROOT).replace("-", "");
    }
}
