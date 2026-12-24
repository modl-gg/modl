package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.AutomatedActionRule;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.episode.RaidDetector;
import gg.modl.backend.livemoderation.episode.SignalSource;
import gg.modl.backend.livemoderation.escalate.LiveEscalator;
import gg.modl.backend.livemoderation.escalate.LiveVerdict;
import gg.modl.backend.livemoderation.outcome.EpisodeDraft;
import gg.modl.backend.livemoderation.outcome.EpisodeWrite;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.LiveOutcomeWriter;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveOutcomePolicy;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class EpisodeHandler {
    private final ServerChatWindow window;
    private final FlaggedSpeech flaggedSpeech;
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
    private final LiveContextCapture contextCapture;
    private final InstanceContext instanceContext;

    public EpisodeHandler(ServerChatWindow window, FlaggedSpeech flaggedSpeech, PendingFlags pendingFlags, RaidDetector raids,
                          DegradationLadder ladder, LiveEscalator escalator, LiveOutcomeWriter writer, LiveAlerts alerts, LiveCalibration calibration,
                          ReadinessCalculator readiness, AIModerationSettingsService aiSettings, AiPunishmentEligibility eligibility,
                          PunishmentTypeService punishmentTypes, LiveContextCapture contextCapture, InstanceContext instanceContext) {
        this.window = window;
        this.flaggedSpeech = flaggedSpeech;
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
        this.contextCapture = contextCapture;
        this.instanceContext = instanceContext;
    }

    Optional<PendingEscalation> route(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        if (!settings.opensEpisodes(candidate.source())) {
            return Optional.empty();
        }
        Set<LiveAlertKind> matched = matchedAlerts(settings, candidate);
        if (!candidate.quotable() || collapsedIntoRaid(candidate, matched, now)) {
            countStrongest(candidate);
            alert(matched, candidate, Optional.empty());
            return Optional.empty();
        }
        LadderState state = ladder.current(settings.escalation().limits());
        if (!state.tickets()) {
            directTarget(settings, candidate).or(() -> candidate.strongest().map(LiveSignal::target)).ifPresent(pendingFlags::count);
            alert(matched, candidate, Optional.empty());
            return Optional.empty();
        }
        PendingEscalation pending = new PendingEscalation(settings, candidate, contextOf(settings, candidate, now), matched,
            calibration.fingerprint(settings, candidate.source()));
        if (settings.escalation().enabled() && state.escalates(candidate.severity()) && escalator.available()) {
            return Optional.of(pending);
        }
        conclude(pending, Optional.empty());
        return Optional.empty();
    }

    private boolean collapsedIntoRaid(EpisodeCandidate candidate, Set<LiveAlertKind> matched, Instant now) {
        return switch (candidate.source()) {
            case CHAT -> {
                boolean exempt = candidate.severity() >= LadderState.SEVERE || !matched.isEmpty();
                List<String> lines = candidate.signals().stream()
                    .map(signal -> RaidDetector.normalized(signal.line().text()))
                    .distinct()
                    .toList();
                yield raids.collapse(candidate.serverName(), candidate.playerId(), lines, exempt, now) == RaidDetector.Collapse.COLLAPSED;
            }
            case VOICE -> false;
        };
    }

    private List<WindowLine> contextOf(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        return switch (candidate.source()) {
            case CHAT -> window.contextFor(candidate.serverName(), candidate.playerId(), candidate.username(), now,
                settings.escalation().contextLines(), Duration.ofSeconds(settings.escalation().contextSeconds()));
            case VOICE -> flaggedSpeech.linesAround(candidate, settings.escalation().contextLines());
        };
    }

    List<Optional<LiveVerdict>> escalate(List<PendingEscalation> batch) {
        Server server = instanceContext.instance();
        List<AIPunishmentConfig> offered = eligibility.offered(server, aiSettings.getAIModerationSettings(server));
        List<ReportEvidence> evidence = batch.stream().map(PendingEscalation::evidence).toList();
        return escalator.escalate(evidence, offered, batch.getFirst().settings().escalation().limits());
    }

    void conclude(PendingEscalation pending, Optional<LiveVerdict> verdict) {
        alert(pending.alerts(), pending.candidate(), outcomeOf(pending, verdict));
    }

    private Optional<String> outcomeOf(PendingEscalation pending, Optional<LiveVerdict> verdict) {
        if (verdict.isPresent()) {
            if (!verdict.get().violation()) {
                return Optional.empty();
            }
            String target = verdict.get().outcomeTarget().orElseThrow();
            return record(pending, target, verdict.get().verdict().result(), automatedMute(pending, verdict.get(), target));
        }
        Optional<String> direct = directTarget(pending.settings(), pending.candidate());
        if (direct.isEmpty()) {
            countStrongest(pending.candidate());
            return Optional.empty();
        }
        return record(pending, direct.get(), null, null);
    }

    private Optional<String> record(PendingEscalation pending, String target, @Nullable AIAnalysisResult verdict,
                                    EpisodeDraft.@Nullable AutomatedMute act) {
        EpisodeCandidate candidate = pending.candidate();
        EpisodeWrite written = writer.record(new EpisodeDraft(candidate.playerId(), candidate.minecraftUuid(), candidate.username(),
            target, candidate.source(), evidenceOf(pending), verdict, pending.fingerprint(), act),
            pending.settings().outcomes().automodTicketsPerDay());
        if (written.result() == EpisodeWrite.Result.TICKET_LIMIT) {
            pendingFlags.count(target);
        }
        String ticketId = written.ticketId();
        if (ticketId != null && candidate.source() == EpisodeSource.VOICE) {
            contextCapture.request(candidate.minecraftUuid(), ticketId);
        }
        return Optional.ofNullable(written.ticketId());
    }

    private EpisodeDraft.@Nullable AutomatedMute automatedMute(PendingEscalation pending, LiveVerdict verdict, String target) {
        if (pending.candidate().source() != EpisodeSource.CHAT) {
            return null;
        }
        LiveModerationSettings settings = pending.settings();
        AIAnalysisResult result = verdict.verdict().result();
        AIAnalysisResult.SuggestedAction suggestion = result.getSuggestedAction();
        if (!settings.chatMode().mayAct() || suggestion == null || !settings.outcomes().acts(target)) {
            return null;
        }
        Server server = instanceContext.instance();
        AIModerationSettings ai = aiSettings.getAIModerationSettings(server);
        if (!AutomatedActionRule.permits(verdict.verdict(), ai)) {
            return null;
        }
        Integer minutes = settings.outcomes().ruleFor(target).map(LiveOutcomePolicy.OutcomeRule::maxMinutes).orElse(null);
        if (minutes == null || !readiness.of(target, pending.fingerprint()).ready()) {
            return null;
        }
        int ordinal = suggestion.getPunishmentTypeId();
        boolean mute = punishmentTypes.getPunishmentTypeByOrdinal(server, ordinal).filter(PunishmentType::producesMutes).isPresent();
        if (!mute || !eligibility.accepts(server, ai, ordinal, suggestion.getSeverity())) {
            return null;
        }
        return new EpisodeDraft.AutomatedMute(ordinal, suggestion.getSeverity(), minutes, result.getAnalysis());
    }

    private void countStrongest(EpisodeCandidate candidate) {
        candidate.strongest().map(LiveSignal::target).ifPresent(pendingFlags::count);
    }

    private void alert(Set<LiveAlertKind> matched, EpisodeCandidate candidate, Optional<String> ticketId) {
        for (LiveAlertKind kind : matched) {
            alerts.priority(kind, candidate.playerId(), candidate.username(), candidate.serverName(), ticketId.orElse(null));
        }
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

    private static Optional<String> directTarget(LiveModerationSettings settings, EpisodeCandidate candidate) {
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

    private static List<EpisodeEvidence> evidenceOf(PendingEscalation pending) {
        EpisodeCandidate candidate = pending.candidate();
        return pending.lines().stream()
            .map(line -> evidenceOf(line, candidate.serverName(), line.playerId().equals(candidate.playerId())))
            .toList();
    }

    private static EpisodeEvidence evidenceOf(WindowLine line, String serverName, boolean bySubject) {
        SpokenLine spoken = line.spoken();
        if (spoken == null) {
            return EpisodeEvidence.chat(line.chatLogId(), line.evidenceText(), line.sentAt(), serverName, bySubject);
        }
        return EpisodeEvidence.voice(new EpisodeEvidence.SpokenQuote(spoken.keptClipId(), spoken.speakerUuid(), spoken.lineKey()),
            line.sentAt(), serverName, bySubject);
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
}
