package gg.modl.backend.infrastructure.overload;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import java.time.Duration;

final class LargeAnswers {
    static final long LARGE_BYTES = 256L * 1024;
    private static final int MAX_REMEMBERED = 1_000;
    private static final int COPIES_WHILE_BUILDING = 2;
    private static final Duration REMEMBERED_FOR = Duration.ofMinutes(10);

    private final Cache<String, Long> sizes = Caches.newBuilder()
        .maximumSize(MAX_REMEMBERED)
        .expireAfterWrite(REMEMBERED_FOR)
        .build();

    long expectedBytes(String path) {
        Long size = sizes.getIfPresent(path);
        return size == null ? 0 : size * COPIES_WHILE_BUILDING;
    }

    void remember(String path, long bytes) {
        if (bytes >= LARGE_BYTES) {
            sizes.put(path, bytes);
        }
    }
}
