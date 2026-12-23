package gg.modl.voice.recording;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MicActivityMeter {
    public static final long CONTINUOUS_MS = 60_000L;
    public static final long GAP_MS = 1_000L;
    public static final long RECORD_INTERVAL_MS = 5L * 60_000L;

    private final Map<UUID, Activity> activity = new ConcurrentHashMap<>();

    public void onPacket(UUID speaker, int length, long nowMs) {
        Activity current = activity.get(speaker);
        if (current == null) {
            current = new Activity();
            Activity raced = activity.putIfAbsent(speaker, current);
            if (raced != null) current = raced;
        }
        current.packet(length, nowMs);
    }

    public List<DisruptiveEpisode> drain(long nowMs) {
        List<DisruptiveEpisode> episodes = new ArrayList<>();
        for (Map.Entry<UUID, Activity> entry : activity.entrySet()) {
            DisruptiveEpisode episode = entry.getValue().episode(entry.getKey(), nowMs);
            if (episode != null) episodes.add(episode);
        }
        return episodes;
    }

    public void forget(UUID speaker) {
        activity.remove(speaker);
    }

    private static final class Activity {
        private long runStartMs = -1;
        private long lastPacketMs = -1;
        private long runBytes;
        private long lastRecordedMs = Long.MIN_VALUE / 2;

        synchronized void packet(int length, long nowMs) {
            if (runStartMs < 0 || nowMs - lastPacketMs > GAP_MS) {
                runStartMs = nowMs;
                runBytes = 0;
            }
            lastPacketMs = nowMs;
            runBytes += length;
        }

        synchronized @Nullable DisruptiveEpisode episode(UUID speaker, long nowMs) {
            if (runStartMs < 0) return null;
            long continuous = lastPacketMs - runStartMs;
            if (continuous < CONTINUOUS_MS || nowMs - lastRecordedMs < RECORD_INTERVAL_MS) return null;
            lastRecordedMs = nowMs;
            return new DisruptiveEpisode(speaker, runStartMs, continuous, runBytes * 1000L / Math.max(1L, continuous));
        }
    }
}
