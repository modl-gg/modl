package gg.modl.backend.livemoderation.episode;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import gg.modl.backend.livemoderation.repository.EpisodeSource;

public record EpisodeCandidate(String playerId, String minecraftUuid, String username, String serverName, List<LiveSignal> signals) {
    public EpisodeCandidate {
        signals = List.copyOf(signals);
    }

    public EpisodeSource source() {
        return !signals.isEmpty() && signals.getFirst().line().spoken() != null ? EpisodeSource.VOICE : EpisodeSource.CHAT;
    }

    public int severity() {
        return signals.stream().mapToInt(LiveSignal::severity).max().orElse(0);
    }

    public Optional<LiveSignal> strongest() {
        return signals.stream().max(Comparator.comparingInt(LiveSignal::severity).thenComparingDouble(LiveSignal::score));
    }
}
