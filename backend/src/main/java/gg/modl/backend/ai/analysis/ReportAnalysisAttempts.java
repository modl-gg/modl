package gg.modl.backend.ai.analysis;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class ReportAnalysisAttempts {
    static final int MAX_FAILURES = 3;
    private static final int CAPACITY = 10_000;
    private static final Duration REMEMBERED = Duration.ofHours(2);

    private final Cache<String, Integer> failures = Caches.newBuilder()
        .maximumSize(CAPACITY)
        .expireAfterWrite(REMEMBERED)
        .build();

    public void record(String ticketId, AnalysisAttempt attempt) {
        switch (attempt) {
            case SETTLED -> failures.put(ticketId, MAX_FAILURES);
            case FAILED -> failures.asMap().merge(ticketId, 1, Integer::sum);
            case DEFERRED -> {
            }
        }
    }

    public boolean mayTry(String ticketId) {
        Integer failed = failures.getIfPresent(ticketId);
        return failed == null || failed < MAX_FAILURES;
    }
}
