package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class RecentVoiceClips {
    static final long TOLERANCE_MS = 500L;
    static final int MAX_CLIPS_PER_TARGET = 4;
    static final int MAX_TARGETS = 512;

    private final Map<UUID, Deque<Tracked>> clips = new HashMap<>();

    synchronized @Nullable CompletableFuture<VoiceClipOutcome> covering(UUID target, List<TimeSpan> heard, long nowMs, long maxAgeMs) {
        if (heard.isEmpty()) return null;
        Deque<Tracked> tracked = clips.get(target);
        if (tracked == null) return null;
        prune(tracked, nowMs, maxAgeMs);
        if (tracked.isEmpty()) {
            clips.remove(target);
            return null;
        }
        for (Tracked clip : tracked) {
            if (clip.covers(heard)) return clip.outcome;
        }
        return null;
    }

    synchronized Tracked track(UUID target, List<TimeSpan> heard, long startedAtMs, CompletableFuture<VoiceClipOutcome> outcome) {
        if (!clips.containsKey(target) && clips.size() >= MAX_TARGETS) dropOldestTarget();
        Deque<Tracked> tracked = clips.computeIfAbsent(target, ignored -> new ArrayDeque<>());
        Tracked clip = new Tracked(target, startedAtMs, heard, outcome);
        tracked.addFirst(clip);
        while (tracked.size() > MAX_CLIPS_PER_TARGET) tracked.removeLast();
        return clip;
    }

    synchronized void clear() {
        clips.clear();
    }

    static List<TimeSpan> targetSpans(VoiceClipManifest manifest) {
        long startedAt = manifest.getClipStartedAtMs();
        for (VoiceTrack track : manifest.getTracksList()) {
            if (track.getRole() != VoiceTrackRole.VOICE_TRACK_ROLE_TARGET) continue;
            List<TimeSpan> spans = new ArrayList<>(track.getSpansCount());
            for (VoiceSpan span : track.getSpansList()) {
                spans.add(new TimeSpan(startedAt + span.getStartMs(), startedAt + span.getEndMs()));
            }
            return Collections.unmodifiableList(spans);
        }
        return Collections.emptyList();
    }

    private synchronized void cover(Tracked clip, List<TimeSpan> covered) {
        if (covered.isEmpty()) {
            forget(clip);
            return;
        }
        clip.covered = covered;
    }

    private synchronized void forget(Tracked clip) {
        Deque<Tracked> tracked = clips.get(clip.target);
        if (tracked == null) return;
        tracked.remove(clip);
        if (tracked.isEmpty()) clips.remove(clip.target);
    }

    private static void prune(Deque<Tracked> tracked, long nowMs, long maxAgeMs) {
        Iterator<Tracked> clips = tracked.iterator();
        while (clips.hasNext()) {
            Tracked clip = clips.next();
            if (nowMs - clip.startedAtMs > maxAgeMs || clip.refused()) clips.remove();
        }
    }

    private void dropOldestTarget() {
        UUID oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Map.Entry<UUID, Deque<Tracked>> entry : clips.entrySet()) {
            Tracked newest = entry.getValue().peekFirst();
            long at = newest == null ? Long.MIN_VALUE : newest.startedAtMs;
            if (at < oldestAt) {
                oldestAt = at;
                oldest = entry.getKey();
            }
        }
        if (oldest != null) clips.remove(oldest);
    }

    final class Tracked {
        private final UUID target;
        private final long startedAtMs;
        private final CompletableFuture<VoiceClipOutcome> outcome;
        private List<TimeSpan> covered;

        private Tracked(UUID target, long startedAtMs, List<TimeSpan> heard, CompletableFuture<VoiceClipOutcome> outcome) {
            this.target = target;
            this.startedAtMs = startedAtMs;
            this.covered = Collections.unmodifiableList(new ArrayList<>(heard));
            this.outcome = outcome;
        }

        void captured(VoiceClipManifest manifest) {
            cover(this, targetSpans(manifest));
        }

        void forget() {
            RecentVoiceClips.this.forget(this);
        }

        private boolean refused() {
            if (!outcome.isDone()) return false;
            VoiceClipOutcome settled = outcome.getNow(null);
            return settled == null || !settled.isCaptured();
        }

        private boolean covers(List<TimeSpan> heard) {
            for (TimeSpan span : heard) {
                if (!coveredSpan(span)) return false;
            }
            return true;
        }

        private boolean coveredSpan(TimeSpan span) {
            for (TimeSpan clip : covered) {
                if (clip.startMs() - TOLERANCE_MS <= span.startMs() && span.endMs() <= clip.endMs() + TOLERANCE_MS) return true;
            }
            return false;
        }
    }
}
