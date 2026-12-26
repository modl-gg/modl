package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.RecentlyUsed;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public class EpisodeTracker {
    static final int CAPACITY = 10_000;
    static final Duration DEBOUNCE = Duration.ofSeconds(20);
    static final int MAX_SIGNALS = 20;
    static final Duration RETRY_AFTER_NO_ANSWER = Duration.ofSeconds(60);

    private final Map<String, PlayerEpisodes> players = RecentlyUsed.atMost(CAPACITY);

    public synchronized boolean offer(List<LiveSignal> signals, Instant now) {
        boolean accepted = false;
        for (LiveSignal signal : signals) {
            accepted |= players.computeIfAbsent(signal.playerId(), PlayerEpisodes::new).add(signal, now);
        }
        return accepted;
    }

    public synchronized boolean mayOpenEpisode(String playerId, int severity, Set<LiveAlertKind> alertKinds, Instant now,
                                               EpisodePacing pacing) {
        PlayerEpisodes episodes = players.get(playerId);
        if (episodes == null) {
            return true;
        }
        if (!episodes.hasRoomFor(alertKinds)) {
            return false;
        }
        Instant firstSignalAt = episodes.firstSignalAt != null ? episodes.firstSignalAt : now;
        int strongest = episodes.pending.stream().mapToInt(LiveSignal::severity).reduce(severity, Math::max);
        Set<LiveAlertKind> kinds = new HashSet<>(alertKinds);
        kinds.addAll(episodes.pendingAlertKinds());
        return !episodes.holdsBack(strongest, kinds, firstSignalAt.plus(DEBOUNCE), pacing);
    }

    public synchronized DueEpisodes due(Instant now, EpisodePacing pacing) {
        List<EpisodeCandidate> opening = new ArrayList<>();
        List<EpisodeCandidate> heldBack = new ArrayList<>();
        for (PlayerEpisodes episodes : players.values()) {
            if (episodes.pending.isEmpty() || episodes.inFlight || episodes.firstSignalAt == null
                || episodes.firstSignalAt.plus(DEBOUNCE).isAfter(now)) {
                continue;
            }
            EpisodeCandidate candidate = episodes.takePending();
            if (episodes.holdsBack(candidate.severity(), candidate.alertKinds(), now, pacing)) {
                heldBack.add(candidate);
                continue;
            }
            episodes.inFlight = true;
            opening.add(candidate);
        }
        return new DueEpisodes(opening, heldBack);
    }

    public synchronized void defer(EpisodeCandidate candidate, Instant now) {
        PlayerEpisodes episodes = players.get(candidate.playerId());
        if (episodes != null) {
            episodes.putBack(candidate.signals(), now);
        }
    }

    public synchronized void finished(String playerId, Instant now, int severity, boolean answered) {
        PlayerEpisodes episodes = players.get(playerId);
        if (episodes != null) {
            episodes.inFlight = false;
            episodes.lastEscalatedAt = now;
            episodes.lastSeverity = severity;
            episodes.lastAnswered = answered;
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

    public synchronized List<EpisodeCandidate> clear() {
        List<EpisodeCandidate> dropped = players.values().stream()
            .filter(episodes -> !episodes.pending.isEmpty())
            .map(PlayerEpisodes::takePending)
            .toList();
        players.clear();
        return dropped;
    }

    private static final class PlayerEpisodes {
        private final String playerId;
        private @Nullable String minecraftUuid;
        private List<LiveSignal> pending = new ArrayList<>();
        private @Nullable Instant firstSignalAt;
        private boolean inFlight;
        private @Nullable Instant lastEscalatedAt;
        private int lastSeverity;
        private boolean lastAnswered;

        private PlayerEpisodes(String playerId) {
            this.playerId = playerId;
        }

        private boolean add(LiveSignal signal, Instant now) {
            minecraftUuid = signal.minecraftUuid();
            if (!hasRoomFor(signal.alertKinds())) {
                return false;
            }
            if (pending.isEmpty()) {
                firstSignalAt = now;
            }
            pending.add(signal);
            return true;
        }

        private boolean hasRoomFor(Set<LiveAlertKind> alertKinds) {
            return pending.size() < MAX_SIGNALS || !pendingAlertKinds().containsAll(alertKinds);
        }

        private Set<LiveAlertKind> pendingAlertKinds() {
            return pending.stream().flatMap(signal -> signal.alertKinds().stream()).collect(Collectors.toUnmodifiableSet());
        }

        private EpisodeCandidate takePending() {
            LiveSignal first = pending.getFirst();
            EpisodeCandidate candidate = new EpisodeCandidate(first.playerId(), first.minecraftUuid(), first.username(),
                first.serverName(), pending);
            pending = new ArrayList<>();
            firstSignalAt = null;
            return candidate;
        }

        private void putBack(List<LiveSignal> deferred, Instant now) {
            List<LiveSignal> newer = pending;
            pending = new ArrayList<>(deferred);
            for (LiveSignal signal : newer) {
                if (hasRoomFor(signal.alertKinds())) {
                    pending.add(signal);
                }
            }
            firstSignalAt = now;
            inFlight = false;
        }

        private Duration pause(EpisodePacing pacing) {
            boolean retriesSooner = !lastAnswered && pacing.cooldown().compareTo(RETRY_AFTER_NO_ANSWER) > 0;
            return retriesSooner ? RETRY_AFTER_NO_ANSWER : pacing.cooldown();
        }

        private boolean holdsBack(int severity, Set<LiveAlertKind> alertKinds, Instant at, EpisodePacing pacing) {
            boolean coolsDown = lastEscalatedAt != null && lastEscalatedAt.plus(pause(pacing)).isAfter(at) && severity <= lastSeverity;
            return coolsDown && !pacing.owesAlert(playerId, alertKinds);
        }
    }
}
