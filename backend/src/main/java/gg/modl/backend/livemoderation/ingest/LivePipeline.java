package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.rules.CompiledRules;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.rules.ResolvedHit;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.ScreenItem;
import gg.modl.backend.livemoderation.screen.ScreenOutcome;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.player.service.StoredChatLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.server.connection.OnlinePlayerCount;
import java.time.Clock;
import java.time.Duration;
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
public class LivePipeline {
    static final int MAX_SCREEN_LINES_PER_PLAYER = 10;
    static final int MAX_SCREEN_PLAYERS = 500;
    static final int SEVERITY_FLAG = 1;
    static final int SEVERITY_SCREENED = 2;
    static final int SEVERITY_SEVERE = LadderState.SEVERE;
    private static final Comparator<EpisodeCandidate> STRONGEST_FIRST = Comparator
        .comparingInt(EpisodeCandidate::severity)
        .thenComparingDouble(candidate -> candidate.strongest().map(LiveSignal::score).orElse(0.0))
        .reversed();

    private final LiveModerationSettingsStore settingsStore;
    private final LiveRuleCompiler compiler;
    private final ServerChatWindow window;
    private final LiveScreening screening;
    private final EpisodeTracker tracker;
    private final RaidDetector raids;
    private final EpisodeHandler episodes;
    private final LiveEscalationPool escalations;
    private final LiveAlerts alerts;
    private final OnlinePlayerCount onlinePlayers;
    private final LiveStats stats;
    private final Clock clock;
    private final Map<String, PendingScreen> screenBuffer = new LinkedHashMap<>();
    private Instant nextScreenAt = Instant.EPOCH;

    public LivePipeline(LiveModerationSettingsStore settingsStore, LiveRuleCompiler compiler, ServerChatWindow window,
                        LiveScreening screening, EpisodeTracker tracker, RaidDetector raids, EpisodeHandler episodes,
                        LiveEscalationPool escalations, LiveAlerts alerts, OnlinePlayerCount onlinePlayers, LiveStats stats,
                        Clock clock) {
        this.settingsStore = settingsStore;
        this.compiler = compiler;
        this.window = window;
        this.screening = screening;
        this.tracker = tracker;
        this.raids = raids;
        this.episodes = episodes;
        this.escalations = escalations;
        this.alerts = alerts;
        this.onlinePlayers = onlinePlayers;
        this.stats = stats;
        this.clock = clock;
    }

    public void accept(StoredChatLine line) {
        LiveModerationSettings settings = settingsStore.current();
        if (!settings.chatMode().ingests()) {
            return;
        }
        Instant now = clock.instant();
        stats.add(LiveStats.Counter.LINES, 1);
        WindowLine windowLine = new WindowLine(line.chatLogId(), line.playerId(), line.username(), line.text(), line.sentAt());
        window.append(line.serverName(), windowLine);
        CompiledRules rules = compiler.compiled(settings.rules());
        List<ResolvedHit> flags = rules.resolve(line.ruleHits()).stream().filter(hit -> hit.severity() >= SEVERITY_FLAG).toList();
        if (settings.chatMode().opensEpisodes()) {
            raids.line(line.serverName(), line.playerId(), RaidDetector.normalized(line.text()), !line.blocked() && !flags.isEmpty(), now,
                settings.raid()).ifPresent(this::raidAlert);
        }
        for (ResolvedHit hit : flags) {
            tracker.offer(new LiveSignal(line.playerId(), line.minecraftUuid(), line.username(), line.serverName(), SignalSource.RULES,
                ScreeningKind.NONE, hit.outcomeTarget(), null, 1.0, hit.severity(), windowLine), now);
        }
        if (!flags.isEmpty()) {
            stats.add(LiveStats.Counter.FLAGS, 1);
            if (settings.chatMode().opensEpisodes()) {
                raids.flagged(line.serverName(), line.playerId(), now, onlinePlayers.on(line.serverName()), settings.raid())
                    .ifPresent(this::raidAlert);
            }
        }
        if (!line.blocked()) {
            bufferForScreening(line, windowLine);
        }
    }

    public void tick() {
        LiveModerationSettings settings = settingsStore.current();
        if (!settings.chatMode().ingests()) {
            screenBuffer.clear();
            return;
        }
        Instant now = clock.instant();
        if (!now.isBefore(nextScreenAt)) {
            nextScreenAt = now.plusSeconds(settings.screen().windowSeconds());
            screenBuffered(settings, now);
        }
        Duration cooldown = Duration.ofSeconds(settings.escalation().limits().playerCooldownSeconds());
        List<EpisodeCandidate> due = new ArrayList<>(tracker.due(now, cooldown));
        due.sort(STRONGEST_FIRST);
        Map<String, List<PendingEscalation>> byServer = new LinkedHashMap<>();
        for (EpisodeCandidate candidate : due) {
            try {
                Optional<PendingEscalation> pending = episodes.route(settings, candidate, now);
                if (pending.isPresent()) {
                    byServer.computeIfAbsent(candidate.serverName(), ignored -> new ArrayList<>()).add(pending.get());
                    continue;
                }
            } catch (RuntimeException failed) {
                log.warn("Live moderation could not record an episode for player {}", candidate.playerId(), failed);
            }
            finished(candidate);
        }
        byServer.values().forEach(this::dispatch);
    }

    private void dispatch(List<PendingEscalation> serverWindow) {
        for (int from = 0; from < serverWindow.size(); from += LiveEscalator.MAX_EPISODES_PER_CALL) {
            List<PendingEscalation> batch = List.copyOf(
                serverWindow.subList(from, Math.min(serverWindow.size(), from + LiveEscalator.MAX_EPISODES_PER_CALL)));
            int concurrent = batch.getFirst().settings().escalation().limits().concurrentCalls();
            if (!escalations.submit(concurrent, () -> escalate(batch))) {
                concludeAll(batch, Collections.nCopies(batch.size(), Optional.empty()));
            }
        }
    }

    private void escalate(List<PendingEscalation> batch) {
        List<Optional<LiveVerdict>> verdicts;
        try {
            verdicts = episodes.escalate(batch);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not escalate {} episodes", batch.size(), failed);
            verdicts = Collections.nCopies(batch.size(), Optional.empty());
        }
        concludeAll(batch, verdicts);
    }

    private void concludeAll(List<PendingEscalation> batch, List<Optional<LiveVerdict>> verdicts) {
        for (int index = 0; index < batch.size(); index++) {
            PendingEscalation pending = batch.get(index);
            try {
                episodes.conclude(pending, verdicts.get(index));
            } catch (RuntimeException failed) {
                log.warn("Live moderation could not record an episode for player {}", pending.candidate().playerId(), failed);
            } finally {
                finished(pending.candidate());
            }
        }
    }

    private void finished(EpisodeCandidate candidate) {
        tracker.finished(candidate.playerId(), clock.instant(), candidate.severity());
    }

    private void bufferForScreening(StoredChatLine line, WindowLine windowLine) {
        PendingScreen pending = screenBuffer.get(line.playerId());
        if (pending == null) {
            if (screenBuffer.size() >= MAX_SCREEN_PLAYERS) {
                return;
            }
            pending = new PendingScreen(line, new ArrayList<>());
            screenBuffer.put(line.playerId(), pending);
        }
        if (pending.lines().size() < MAX_SCREEN_LINES_PER_PLAYER) {
            pending.lines().add(windowLine);
        }
    }

    private void screenBuffered(LiveModerationSettings settings, Instant now) {
        if (screenBuffer.isEmpty()) {
            return;
        }
        List<PendingScreen> pending = List.copyOf(screenBuffer.values());
        screenBuffer.clear();
        List<ScreenItem> items = pending.stream()
            .map(screen -> new ScreenItem(screen.first().playerId(), screen.lines().stream().map(WindowLine::text).toList()))
            .toList();
        ScreenOutcome outcome = screening.screen(items);
        stats.add(LiveStats.Counter.SCREENED_LINES, items.stream()
            .filter(item -> outcome.scores().containsKey(item.subjectPlayerId()))
            .mapToLong(item -> item.lines().size())
            .sum());
        for (PendingScreen screen : pending) {
            StoredChatLine first = screen.first();
            outcome.of(first.playerId()).strongestOver(settings.screen()).ifPresent(category -> {
                int severity = settings.outcomes().ticketsWithoutEscalation(outcome.kind(), category.getValue())
                    ? SEVERITY_SEVERE : SEVERITY_SCREENED;
                WindowLine last = screen.lines().getLast();
                tracker.offer(new LiveSignal(first.playerId(), first.minecraftUuid(), first.username(), first.serverName(),
                    SignalSource.SCREENING, outcome.kind(), null, category.getKey(), category.getValue(), severity, last), now);
                if (settings.chatMode().opensEpisodes()) {
                    raids.flagged(first.serverName(), first.playerId(), now, onlinePlayers.on(first.serverName()), settings.raid())
                        .ifPresent(this::raidAlert);
                }
            });
        }
    }

    private void raidAlert(RaidDetector.RaidVerdict raid) {
        alerts.raid(raid.server(), raid.players());
    }

    private record PendingScreen(StoredChatLine first, List<WindowLine> lines) {
    }
}
