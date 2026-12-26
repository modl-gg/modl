package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.episode.DueEpisodes;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.EpisodePacing;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class EpisodeDispatcher {
    private static final Comparator<EpisodeCandidate> STRONGEST_FIRST = Comparator
        .comparingInt(EpisodeCandidate::severity)
        .thenComparingDouble(candidate -> candidate.strongest().map(LiveSignal::score).orElse(0.0))
        .reversed();

    private final EpisodeHandler episodes;
    private final LiveEscalationPool escalations;
    private final LiveAlerts alerts;
    private final KeptClips clips;
    private final Clock clock;

    public EpisodeDispatcher(EpisodeHandler episodes, LiveEscalationPool escalations, LiveAlerts alerts, KeptClips clips, Clock clock) {
        this.episodes = episodes;
        this.escalations = escalations;
        this.alerts = alerts;
        this.clips = clips;
        this.clock = clock;
    }

    public void dispatchDue(EpisodeTracker tracker, LiveModerationSettings settings, Instant now) {
        DueEpisodes due = tracker.due(now, EpisodePacing.of(settings, alerts));
        List<EpisodeCandidate> opening = due.opening().stream().sorted(STRONGEST_FIRST).toList();
        Map<String, List<PendingEscalation>> byServer = new LinkedHashMap<>();
        for (EpisodeCandidate candidate : opening) {
            switch (route(settings, candidate, now)) {
                case EpisodeRoute.Escalate(PendingEscalation pending) ->
                    byServer.computeIfAbsent(candidate.serverName(), ignored -> new ArrayList<>()).add(pending);
                case EpisodeRoute.Ended(EpisodeEnd end) -> finish(tracker, candidate, end);
                case EpisodeRoute.Deferred() -> tracker.defer(candidate, now);
            }
        }
        int concurrentCalls = settings.escalation().limits().concurrentCalls();
        byServer.values().forEach(window -> dispatch(tracker, window, concurrentCalls));
        discardClips(due.heldBack());
    }

    private EpisodeRoute route(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        try {
            return episodes.route(settings, candidate, now);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not record an episode for player {}", candidate.playerId(), failed);
            return new EpisodeRoute.Ended(EpisodeEnd.UNANSWERED);
        }
    }

    public void abandon(EpisodeTracker tracker) {
        discardClips(tracker.clear());
    }

    private void discardClips(List<EpisodeCandidate> dropped) {
        List<String> clipIds = dropped.stream().flatMap(candidate -> candidate.keptClipIds().stream()).distinct().toList();
        if (!clipIds.isEmpty()) {
            clips.discard(clipIds);
        }
    }

    private void dispatch(EpisodeTracker tracker, List<PendingEscalation> serverWindow, int concurrentCalls) {
        for (int from = 0; from < serverWindow.size(); from += LiveEscalator.MAX_EPISODES_PER_CALL) {
            List<PendingEscalation> batch = List.copyOf(
                serverWindow.subList(from, Math.min(serverWindow.size(), from + LiveEscalator.MAX_EPISODES_PER_CALL)));
            if (!escalations.submit(concurrentCalls, () -> escalate(tracker, batch))) {
                concludeAll(tracker, batch, Collections.nCopies(batch.size(), Optional.empty()));
            }
        }
    }

    private void escalate(EpisodeTracker tracker, List<PendingEscalation> batch) {
        List<Optional<LiveVerdict>> verdicts;
        try {
            verdicts = episodes.escalate(batch);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not escalate {} episodes", batch.size(), failed);
            verdicts = Collections.nCopies(batch.size(), Optional.empty());
        }
        concludeAll(tracker, batch, verdicts);
    }

    private void concludeAll(EpisodeTracker tracker, List<PendingEscalation> batch, List<Optional<LiveVerdict>> verdicts) {
        for (int index = 0; index < batch.size(); index++) {
            PendingEscalation pending = batch.get(index);
            finish(tracker, pending.candidate(), conclude(pending, verdicts.get(index)));
        }
    }

    private EpisodeEnd conclude(PendingEscalation pending, Optional<LiveVerdict> verdict) {
        try {
            return episodes.conclude(pending, verdict);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not record an episode for player {}", pending.candidate().playerId(), failed);
            return EpisodeEnd.UNANSWERED;
        }
    }

    private void finish(EpisodeTracker tracker, EpisodeCandidate candidate, EpisodeEnd end) {
        if (end != EpisodeEnd.RECORDED) {
            discardClips(List.of(candidate));
        }
        tracker.finished(candidate.playerId(), clock.instant(), candidate.severity(), end != EpisodeEnd.UNANSWERED);
        episodes.settleRaid(candidate, end);
    }
}
