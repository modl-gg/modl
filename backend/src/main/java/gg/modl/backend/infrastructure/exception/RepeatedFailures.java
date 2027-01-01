package gg.modl.backend.infrastructure.exception;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import java.time.Duration;

final class RepeatedFailures {
    private static final int MAX_REMEMBERED = 200;
    private static final Duration QUIET_TIME = Duration.ofMinutes(1);

    private final Cache<Origin, Boolean> recent = Caches.newBuilder()
        .maximumSize(MAX_REMEMBERED)
        .expireAfterWrite(QUIET_TIME)
        .build();

    boolean isNew(Throwable failure) {
        return recent.asMap().putIfAbsent(Origin.of(failure), Boolean.TRUE) == null;
    }

    private record Origin(Class<?> type, String thrownAt) {
        private static Origin of(Throwable failure) {
            StackTraceElement[] trace = failure.getStackTrace();
            return new Origin(failure.getClass(), trace.length == 0 ? "" : trace[0].toString());
        }
    }
}
