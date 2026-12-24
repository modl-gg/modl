package gg.modl.backend.livemoderation.episode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public class EpisodeTracker {
    static final int CAPACITY = 10_000;
    static final Duration DEBOUNCE = Duration.ofSeconds(20);
    static final int MAX_SIGNALS = 20;

    private final Map<String, PlayerEpisodes> players = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PlayerEpisodes> eldest) {
            return size() > CAPACITY;
        }
    };

    public synchronized void offer(LiveSignal signal, Instant now) {
        PlayerEpisodes episodes = players.computeIfAbsent(signal.playerId(), ignored -> new PlayerEpisodes());
        episodes.minecraftUuid = signal.minecraftUuid();
        if (episodes.pending.isEmpty()) {
            episodes.firstSignalAt = now;
        }
        if (episodes.pending.size() < MAX_SIGNALS) {
            episodes.pending.add(signal);
        }
    }

    public synchronized boolean mayOpenEpisode(String playerId, int severity, Instant now, Duration cooldown) {
        PlayerEpisodes episodes = players.get(playerId);
        if (episodes == null) {
            return true;
        }
        Instant firstSignalAt = episodes.firstSignalAt != null ? episodes.firstSignalAt : now;
        int strongest = episodes.pending.stream().mapToInt(LiveSignal::severity).reduce(severity, Math::max);
        return !episodes.coolsDown(strongest, firstSignalAt.plus(DEBOUNCE), cooldown);
    }

    public synchronized List<EpisodeCandidate> due(Instant now, Duration cooldown) {
        List<EpisodeCandidate> due = new ArrayList<>();
        Iterator<Map.Entry<String, PlayerEpisodes>> entries = players.entrySet().iterator();
        while (entries.hasNext()) {
            PlayerEpisodes episodes = entries.next().getValue();
            if (episodes.pending.isEmpty() || episodes.inFlight || episodes.firstSignalAt == null
                || episodes.firstSignalAt.plus(DEBOUNCE).isAfter(now)) {
                continue;
            }
            LiveSignal first = episodes.pending.getFirst();
            EpisodeCandidate candidate = new EpisodeCandidate(first.playerId(), first.minecraftUuid(), first.username(),
                first.serverName(), episodes.pending);
            episodes.pending = new ArrayList<>();
            episodes.firstSignalAt = null;
            if (episodes.coolsDown(candidate.severity(), now, cooldown)) {
                continue;
            }
            episodes.inFlight = true;
            due.add(candidate);
        }
        return due;
    }

    public synchronized void finished(String playerId, Instant now, int severity) {
        PlayerEpisodes episodes = players.get(playerId);
        if (episodes != null) {
            episodes.inFlight = false;
            episodes.lastEscalatedAt = now;
            episodes.lastSeverity = severity;
        }
    }

    public synchronized List<String> recentlyFlaggedUuids(Instant since, int limit) {
        List<String> flagged = new ArrayList<>();
        List<Map.Entry<String, PlayerEpisodes>> newestFirst = new ArrayList<>(players.entrySet());
        for (int index = newestFirst.size() - 1; index >= 0 && flagged.size() < limit; index--) {
            Instant at = newestFirst.get(index).getValue().lastEscalatedAt;
            if (at != null && !at.isBefore(since)) {
                String uuid = newestFirst.get(index).getValue().minecraftUuid;
                if (uuid != null) {
                    flagged.add(uuid);
                }
            }
        }
        return flagged;
    }

    public synchronized void clear() {
        players.clear();
    }

    private static final class PlayerEpisodes {
        private @Nullable String minecraftUuid;
        private List<LiveSignal> pending = new ArrayList<>();
        private @Nullable Instant firstSignalAt;
        private boolean inFlight;
        private @Nullable Instant lastEscalatedAt;
        private int lastSeverity;

        private boolean coolsDown(int severity, Instant at, Duration cooldown) {
            return lastEscalatedAt != null && lastEscalatedAt.plus(cooldown).isAfter(at) && severity <= lastSeverity;
        }
    }
}
