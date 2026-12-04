package gg.modl.backend.storage.backend;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import gg.modl.backend.storage.ObjectStorage;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class UnansweredBackends {
    static final Duration PAUSE = Duration.ofSeconds(30);

    private final Cache<ObjectStorage, Boolean> paused;

    UnansweredBackends() {
        this(Ticker.systemTicker());
    }

    UnansweredBackends(Ticker ticker) {
        this.paused = Caffeine.newBuilder().weakKeys().expireAfterWrite(PAUSE).ticker(ticker).build();
    }

    boolean answers(ObjectStorage storage) {
        return paused.getIfPresent(storage) == null;
    }

    void pause(ObjectStorage storage, RuntimeException failure) {
        if (paused.asMap().putIfAbsent(storage, Boolean.TRUE) == null) {
            log.warn("A file storage did not answer, so reads skip it for {} seconds: {}", PAUSE.toSeconds(), failure.toString());
        }
    }

    void forgetAll() {
        paused.invalidateAll();
    }
}
