package gg.modl.replay.recording;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class ExpectedRefreshes {
    static final long EXPIRE_MS = 10_000L;

    private final Map<Long, Long> expectedAt = new ConcurrentHashMap<>();

    void expect(long chunkKey, long time) {
        expectedAt.values().removeIf(at -> time - at > EXPIRE_MS);
        expectedAt.put(chunkKey, time);
    }

    boolean take(long chunkKey, long time) {
        Long at = expectedAt.remove(chunkKey);
        return at != null && time - at <= EXPIRE_MS;
    }
}
