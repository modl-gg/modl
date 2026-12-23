package gg.modl.minecraft.core.voice;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class AudienceSampleClock {
    public static final long INTERVAL_MILLIS = 1_000L;
    public static final int MAX_LISTENERS = 64;

    private final ConcurrentMap<UUID, Sample> last = new ConcurrentHashMap<>();

    public boolean due(UUID speaker, long nowMillis, boolean whispering, Object audienceKey) {
        Sample previous = last.get(speaker);
        if (previous != null && nowMillis - previous.at < INTERVAL_MILLIS && previous.whispering == whispering
                && previous.audienceKey.equals(audienceKey)) {
            return false;
        }
        Sample next = new Sample(nowMillis, whispering, audienceKey);
        return previous == null ? last.putIfAbsent(speaker, next) == null : last.replace(speaker, previous, next);
    }

    public void forget(UUID speaker) {
        last.remove(speaker);
    }

    private static final class Sample {
        private final long at;
        private final boolean whispering;
        private final Object audienceKey;

        private Sample(long at, boolean whispering, Object audienceKey) {
            this.at = at;
            this.whispering = whispering;
            this.audienceKey = audienceKey;
        }
    }
}
