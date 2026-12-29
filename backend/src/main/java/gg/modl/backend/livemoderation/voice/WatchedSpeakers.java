package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.EpisodeTrackers;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.livemoderation.repository.WatchCriteriaRepository;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveVoicePolicy;
import gg.modl.backend.livemoderation.settings.LiveVoiceReadiness;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.livemoderation.watch.WatchService;
import gg.modl.backend.network.NetworkWatchLists;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class WatchedSpeakers {
    static final int MAX_WATCHED = WatchService.MAX_WATCHED;
    static final int MAX_CANDIDATES_PER_CRITERION = 2_000;
    static final int REPORTERS = 2;
    static final Duration FLAGS_WITHIN = Duration.ofHours(1);
    static final Duration REPORTS_WITHIN = Duration.ofHours(24);
    static final Duration MUTES_ENDED_WITHIN = Duration.ofDays(7);
    static final Duration NEW_ACCOUNT_AGE = Duration.ofHours(1);
    static final Duration CRITERIA_LIFETIME = Duration.ofMinutes(1);
    static final Duration GRACE = Duration.ofMinutes(2);

    private final LiveWatchRepository watchList;
    private final WatchCriteriaRepository criteria;
    private final EpisodeTracker chatEpisodes;
    private final NetworkWatchLists network;
    private final LiveVoiceCoverage coverage;
    private final LiveVoiceReadiness readiness;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Map<String, Instant> watchedUntil = new ConcurrentHashMap<>();
    private @Nullable StoredCriteria stored;

    public WatchedSpeakers(LiveWatchRepository watchList, WatchCriteriaRepository criteria,
                           @Qualifier(EpisodeTrackers.CHAT) EpisodeTracker chatEpisodes, NetworkWatchLists network,
                           LiveVoiceCoverage coverage, LiveVoiceReadiness readiness, UnitOfWork unitOfWork, Clock clock) {
        this.watchList = watchList;
        this.criteria = criteria;
        this.chatEpisodes = chatEpisodes;
        this.network = network;
        this.coverage = coverage;
        this.readiness = readiness;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public boolean mayBeHeard(String speakerUuid) {
        if (coverage.effective() == LiveVoiceScope.EVERYONE && readiness.transcribesLocally()) {
            return true;
        }
        Instant until = watchedUntil.get(UuidUtils.normalize(speakerUuid));
        return until != null && until.isAfter(clock.instant());
    }

    synchronized List<String> refresh(LiveModerationSettings settings) {
        Instant now = clock.instant();
        List<String> watched = settings.voiceMode().processes() ? online(candidates(settings.voice().watched(), now)) : List.of();
        if (!settings.voiceMode().processes()) {
            watchedUntil.clear();
            stored = null;
        }
        watchedUntil.values().removeIf(until -> !until.isAfter(now));
        watched.forEach(uuid -> watchedUntil.put(uuid, now.plus(GRACE)));
        return watched;
    }

    private List<String> online(Set<String> candidates) {
        return candidates.stream().filter(network::hosts).limit(MAX_WATCHED).toList();
    }

    private Set<String> candidates(LiveVoicePolicy.WatchedCriteria chosen, Instant now) {
        Set<String> candidates = new LinkedHashSet<>();
        if (chosen.staffList()) {
            unitOfWork.read(() -> watchList.findActive(now, MAX_WATCHED)).stream()
                .map(LiveWatchRow::minecraftUuid)
                .forEach(uuid -> add(candidates, uuid));
        }
        if (chosen.liveTextFlags()) {
            chatEpisodes.recentlyFlaggedUuids(now.minus(FLAGS_WITHIN), MAX_CANDIDATES_PER_CRITERION).forEach(uuid -> add(candidates, uuid));
        }
        storedCriteria(chosen, now).forEach(uuid -> add(candidates, uuid));
        return candidates;
    }

    private List<String> storedCriteria(LiveVoicePolicy.WatchedCriteria chosen, Instant now) {
        StoredCriteria known = stored;
        if (known != null && known.chosen().equals(chosen) && known.readAt().plus(CRITERIA_LIFETIME).isAfter(now)) {
            return known.players();
        }
        List<String> players = new ArrayList<>();
        if (chosen.repeatedReports()) {
            players.addAll(unitOfWork.report(() -> criteria.findRepeatedlyReported(now.minus(REPORTS_WITHIN), REPORTERS,
                MAX_CANDIDATES_PER_CRITERION)));
        }
        if (chosen.recentMutes()) {
            players.addAll(unitOfWork.report(() -> criteria.findRecentlyMuted(now.minus(MUTES_ENDED_WITHIN), now,
                MAX_CANDIDATES_PER_CRITERION)));
        }
        if (chosen.newAccounts()) {
            players.addAll(unitOfWork.report(() -> criteria.findNewPlayers(now.minus(NEW_ACCOUNT_AGE), MAX_CANDIDATES_PER_CRITERION)));
        }
        stored = new StoredCriteria(chosen, List.copyOf(players), now);
        return players;
    }

    private static void add(Set<String> candidates, String uuid) {
        candidates.add(UuidUtils.normalize(uuid));
    }

    private record StoredCriteria(LiveVoicePolicy.WatchedCriteria chosen, List<String> players, Instant readAt) {
    }
}
