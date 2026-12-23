package gg.modl.backend.livemoderation.screen;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VerdictCacheTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ScreenScores SCORES = new ScreenScores(Map.of("harassment", 0.4));

    private final VerdictCache cache = new VerdictCache();

    @Test
    void aStoredVerdictIsServedUntilItExpires() {
        cache.put("key", SCORES, NOW);

        assertThat(cache.find("key", NOW.plus(VerdictCache.TIME_TO_LIVE))).contains(SCORES);
        assertThat(cache.find("key", NOW.plus(VerdictCache.TIME_TO_LIVE).plusSeconds(1))).isEmpty();
        assertThat(cache.find("key", NOW)).isEmpty();
    }

    @Test
    void theLeastRecentlyUsedVerdictIsDroppedAtCapacity() {
        for (int index = 0; index < VerdictCache.CAPACITY; index++) {
            cache.put("key-" + index, SCORES, NOW);
        }
        cache.find("key-0", NOW);

        cache.put("overflow", SCORES, NOW);

        assertThat(cache.find("key-0", NOW)).isPresent();
        assertThat(cache.find("key-1", NOW)).isEmpty();
        assertThat(cache.find("overflow", NOW)).isPresent();
    }

    @Test
    void clearingDropsEverything() {
        cache.put("key", SCORES, NOW);
        cache.clear();

        assertThat(cache.find("key", NOW)).isEmpty();
    }
}
