package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.AutomatedActionRule;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveEvidence;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.rules.CompiledRules;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.rules.ResolvedHit;
import gg.modl.backend.livemoderation.screen.LiveScreening;
import gg.modl.backend.livemoderation.screen.ScreenItem;
import gg.modl.backend.livemoderation.screen.ScreenOutcome;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.player.service.StoredChatLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import gg.modl.backend.server.connection.OnlinePlayerCount;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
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
    private final PendingFlags pendingFlags;
    private final RaidDetector raids;
    private final DegradationLadder ladder;
    private final LiveEscalator escalator;
    private final LiveOutcomeWriter writer;
    private final LiveAlerts alerts;
    private final LiveCalibration calibration;
    private final ReadinessCalculator readiness;
    private final AIModerationSettingsService aiSettings;
    private final AiPunishmentEligibility eligibility;
    private final PunishmentTypeService punishmentTypes;
    private final OnlinePlayerCount onlinePlayers;
    private final InstanceContext instanceContext;
    private final LiveStats stats;
    private final Clock clock;
    private final Map<String, PendingScreen> screenBuffer = new LinkedHashMap<>();
    private Instant nextScreenAt = Instant.EPOCH;

    public LivePipeline(LiveModerationSettingsStore settingsStore, LiveRuleCompiler compiler, ServerChatWindow window,
                        LiveScreening screening, EpisodeTracker tracker, PendingFlags pendingFlags, RaidDetector raids,
                        DegradationLadder ladder, LiveEscalator escalator, LiveOutcomeWriter writer, LiveAlerts alerts,
                        LiveCalibration calibration, ReadinessCalculator readiness, AIModerationSettingsService aiSettings,
                        AiPunishmentEligibility eligibility, PunishmentTypeService punishmentTypes, OnlinePlayerCount onlinePlayers,
                        InstanceContext instanceContext, LiveStats stats, Clock clock) {
        this.settingsStore = settingsStore;
        this.compiler = compiler;
        this.window = window;
        this.screening = screening;
        this.tracker = tracker;
        this.pendingFlags = pendingFlags;
        this.raids = raids;
        this.ladder = ladder;
        this.escalator = escalator;
        this.writer = writer;
        this.alerts = alerts;
        this.calibration = calibration;
        this.readiness = readiness;
        this.aiSettings = aiSettings;
        this.eligibility = eligibility;
        this.punishmentTypes = punishmentTypes;
        this.onlinePlayers = onlinePlayers;
        this.instanceContext = instanceContext;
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
            raids.line(line.serverName(), line.playerId(), normalized(line.text()), !line.blocked() && !flags.isEmpty(), now,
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
        for (EpisodeCandidate candidate : due) {
            try {
                handle(settings, candidate, now);
            } catch (RuntimeException failed) {
                log.warn("Live moderation could not record an episode for player {}", candidate.playerId(), failed);
            } finally {
                tracker.finished(candidate.playerId(), now, candidate.severity());
            }
        }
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

    private void handle(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        if (!settings.chatMode().opensEpisodes()) {
            return;
        }
        Set<LiveAlertKind> matched = matchedAlerts(settings, candidate);
        Optional<String> ticketId = raids.collapse(candidate.serverName(), now) == RaidDetector.Collapse.COLLAPSED
            ? countCollapsed(candidate)
            : escalateOrRecord(settings, candidate, now);
        for (LiveAlertKind kind : matched) {
            alerts.priority(kind, candidate.playerId(), candidate.username(), candidate.serverName(), ticketId.orElse(null));
        }
    }

    private Optional<String> countCollapsed(EpisodeCandidate candidate) {
        candidate.strongest().map(LivePipeline::targetOf).ifPresent(pendingFlags::count);
        return Optional.empty();
    }

    private Optional<String> escalateOrRecord(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        LadderState state = ladder.current(settings.escalation().limits());
        Optional<String> directTarget = directTarget(settings, candidate);
        if (!state.tickets()) {
            directTarget.or(() -> candidate.strongest().map(LivePipeline::targetOf)).ifPresent(pendingFlags::count);
            return Optional.empty();
        }
        Server server = instanceContext.instance();
        String fingerprint = calibration.fingerprint(settings);
        List<WindowLine> context = window.contextFor(candidate.serverName(), candidate.playerId(), candidate.username(), now,
            settings.escalation().contextLines(), Duration.ofSeconds(settings.escalation().contextSeconds()));
        if (settings.escalation().enabled() && state.escalates(candidate.severity()) && escalator.available()) {
            AIModerationSettings ai = aiSettings.getAIModerationSettings(server);
            List<AIPunishmentConfig> offered = eligibility.offered(server, ai);
            ReportEvidence evidence = LiveEvidence.of(candidate.username(), context.isEmpty() ? signalLines(candidate) : context);
            stats.add(LiveStats.Counter.ESCALATIONS, 1);
            Optional<LiveVerdict> verdict = escalator.escalate(evidence, offered, settings.escalation().limits());
            if (verdict.isPresent()) {
                if (!verdict.get().violation()) {
                    return Optional.empty();
                }
                String target = verdict.get().outcomeTarget().orElseThrow();
                EpisodeDraft.AutomatedMute act = automatedMute(server, settings, ai, verdict.get(), target, fingerprint);
                return record(settings, candidate, target, evidenceOf(candidate, context), verdict.get().verdict().result(), fingerprint,
                    act);
            }
        }
        return directTarget.flatMap(target -> record(settings, candidate, target, evidenceOf(candidate, context), null, fingerprint, null));
    }

    private void raidAlert(RaidDetector.RaidVerdict raid) {
        alerts.raid(raid.server(), raid.players());
    }

    private static Set<LiveAlertKind> matchedAlerts(LiveModerationSettings settings, EpisodeCandidate candidate) {
        Set<LiveAlertKind> matched = EnumSet.noneOf(LiveAlertKind.class);
        for (LiveAlertKind kind : settings.outcomes().alerts()) {
            if (candidate.signals().stream().anyMatch(signal -> alertMatches(kind, signal))) {
                matched.add(kind);
            }
        }
        return matched;
    }

    private Optional<String> directTarget(LiveModerationSettings settings, EpisodeCandidate candidate) {
        Optional<String> ruleTarget = candidate.signals().stream()
            .filter(signal -> signal.source() == SignalSource.RULES && signal.outcomeTarget() != null)
            .max(Comparator.comparingInt(LiveSignal::severity))
            .map(LiveSignal::outcomeTarget);
        if (ruleTarget.isPresent()) {
            return ruleTarget;
        }
        return candidate.signals().stream()
            .filter(signal -> signal.source() == SignalSource.SCREENING && signal.category() != null
                && settings.outcomes().ticketsWithoutEscalation(signal.screenedBy(), signal.score()))
            .max(Comparator.comparingDouble(LiveSignal::score))
            .map(LiveSignal::category);
    }

    private EpisodeDraft.@Nullable AutomatedMute automatedMute(Server server, LiveModerationSettings settings, AIModerationSettings ai,
                                                               LiveVerdict verdict, String target, String fingerprint) {
        AIAnalysisResult result = verdict.verdict().result();
        AIAnalysisResult.SuggestedAction suggestion = result.getSuggestedAction();
        if (!settings.chatMode().mayAct() || suggestion == null || !settings.outcomes().acts(target)
            || !AutomatedActionRule.permits(verdict.verdict(), ai)) {
            return null;
        }
        Optional<LiveOutcomePolicy.OutcomeRule> rule = settings.outcomes().ruleFor(target);
        Integer minutes = rule.map(LiveOutcomePolicy.OutcomeRule::maxMinutes).orElse(null);
        if (minutes == null || !readiness.of(target, fingerprint).ready()) {
            return null;
        }
        int ordinal = suggestion.getPunishmentTypeId();
        boolean mute = punishmentTypes.getPunishmentTypeByOrdinal(server, ordinal).filter(PunishmentType::producesMutes).isPresent();
        if (!mute || !eligibility.accepts(server, ai, ordinal, suggestion.getSeverity())) {
            return null;
        }
        return new EpisodeDraft.AutomatedMute(ordinal, suggestion.getSeverity(), minutes, result.getAnalysis());
    }

    private Optional<String> record(LiveModerationSettings settings, EpisodeCandidate candidate, String target,
                                    List<EpisodeEvidence> evidence, @Nullable AIAnalysisResult verdict, String fingerprint,
                                    EpisodeDraft.@Nullable AutomatedMute act) {
        EpisodeWrite written = writer.record(new EpisodeDraft(candidate.playerId(), candidate.minecraftUuid(), candidate.username(), target,
            EpisodeSource.CHAT, evidence, verdict, fingerprint, act), settings.outcomes().automodTicketsPerDay());
        return Optional.ofNullable(written.ticketId());
    }

    private static List<WindowLine> signalLines(EpisodeCandidate candidate) {
        return candidate.signals().stream().map(LiveSignal::line).distinct().toList();
    }

    private static List<EpisodeEvidence> evidenceOf(EpisodeCandidate candidate, List<WindowLine> context) {
        List<WindowLine> lines = new ArrayList<>(context);
        signalLines(candidate).stream().filter(line -> !lines.contains(line)).forEach(lines::add);
        lines.sort(Comparator.comparing(WindowLine::sentAt).thenComparingLong(WindowLine::chatLogId));
        return lines.stream()
            .map(line -> new EpisodeEvidence(line.chatLogId(), line.text(), line.sentAt(), candidate.serverName(),
                line.playerId().equals(candidate.playerId())))
            .toList();
    }

    private static String targetOf(LiveSignal signal) {
        if (signal.outcomeTarget() != null) {
            return signal.outcomeTarget();
        }
        return signal.category() != null ? signal.category() : signal.source().name().toLowerCase(Locale.ROOT);
    }

    private static boolean alertMatches(LiveAlertKind kind, LiveSignal signal) {
        if (LiveAlertKind.ofTarget(signal.outcomeTarget()).filter(kind::equals).isPresent()) {
            return true;
        }
        String category = signal.category();
        if (category == null) {
            return false;
        }
        return switch (kind) {
            case SELF_HARM -> category.startsWith("self-harm");
            case THREATS -> category.endsWith("/threatening") || "violence".equals(category);
        };
    }

    static String normalized(String text) {
        return text.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private record PendingScreen(StoredChatLine first, List<WindowLine> lines) {
    }
}
