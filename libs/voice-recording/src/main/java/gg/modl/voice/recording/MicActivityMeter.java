package gg.modl.voice.recording;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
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
        while (true) {
            Activity current = activity.get(speaker);
            if (current == null) {
                Activity created = new Activity();
                current = activity.putIfAbsent(speaker, created);
                if (current == null) current = created;
            }
            if (current.packet(length, nowMs)) return;
            activity.remove(speaker, current);
        }
    }

    public List<DisruptiveEpisode> drain(long nowMs) {
        List<DisruptiveEpisode> episodes = new ArrayList<>();
        Iterator<Map.Entry<UUID, Activity>> entries = activity.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<UUID, Activity> entry = entries.next();
            Activity current = entry.getValue();
            DisruptiveEpisode episode = current.episode(entry.getKey(), nowMs);
            if (episode != null) episodes.add(episode);
            if (current.retireIfIdle(nowMs)) activity.remove(entry.getKey(), current);
        }
        return episodes;
    }

    public void forget(UUID speaker) {
        activity.remove(speaker);
    }

    int trackedSpeakers() {
        return activity.size();
    }

    private static final class Activity {
        private long runStartMs = -1;
        private long lastPacketMs = -1;
        private long runBytes;
        private long lastRecordedMs = Long.MIN_VALUE / 2;
        private long reportedRunStartMs = -1;
        private long reportedUntilMs = -1;
        private boolean retired;

        synchronized boolean packet(int length, long nowMs) {
            if (retired) return false;
            if (runStartMs < 0 || nowMs - lastPacketMs > GAP_MS) {
                runStartMs = nowMs;
                runBytes = 0;
            }
            lastPacketMs = nowMs;
            runBytes += length;
            return true;
        }

        synchronized @Nullable DisruptiveEpisode episode(UUID speaker, long nowMs) {
            if (runStartMs < 0 || nowMs - lastRecordedMs < RECORD_INTERVAL_MS) return null;
            long continuous = lastPacketMs - runStartMs;
            if (continuous < CONTINUOUS_MS) return null;
            boolean reported = runStartMs == reportedRunStartMs;
            boolean live = nowMs - lastPacketMs <= GAP_MS;
            if (reported && (!live || lastPacketMs <= reportedUntilMs)) return null;
            lastRecordedMs = nowMs;
            reportedRunStartMs = runStartMs;
            reportedUntilMs = lastPacketMs;
            return new DisruptiveEpisode(speaker, runStartMs, continuous, runBytes * 1000L / Math.max(1L, continuous));
        }

        synchronized boolean retireIfIdle(long nowMs) {
            if (nowMs - lastPacketMs <= RECORD_INTERVAL_MS) return false;
            retired = true;
            return true;
        }
    }
}
