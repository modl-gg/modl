package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.ingest.SpokenLine;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public record EpisodeCandidate(String playerId, String minecraftUuid, String username, String serverName, List<LiveSignal> signals) {
    public EpisodeCandidate {
        signals = List.copyOf(signals);
    }

    public EpisodeSource source() {
        return !signals.isEmpty() && signals.getFirst().line().spoken() != null ? EpisodeSource.VOICE : EpisodeSource.CHAT;
    }

    public boolean quotable() {
        return signals.stream().map(LiveSignal::line).anyMatch(WindowLine::quotable);
    }

    public int severity() {
        return signals.stream().mapToInt(LiveSignal::severity).max().orElse(0);
    }

    public Set<LiveAlertKind> alertKinds() {
        return signals.stream().flatMap(signal -> signal.alertKinds().stream()).collect(Collectors.toUnmodifiableSet());
    }

    public List<String> keptClipIds() {
        return signals.stream()
            .map(signal -> signal.line().spoken())
            .filter(Objects::nonNull)
            .filter(SpokenLine::kept)
            .map(SpokenLine::keptClipId)
            .distinct()
            .toList();
    }

    public Instant newestSignalAt() {
        return signals.stream().map(signal -> signal.line().sentAt()).max(Comparator.naturalOrder()).orElseThrow();
    }

    public Optional<LiveSignal> strongest() {
        return signals.stream().max(Comparator.comparingInt(LiveSignal::severity).thenComparingDouble(LiveSignal::score));
    }
}
