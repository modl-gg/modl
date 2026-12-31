package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.AutomatedActionRule;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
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
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class EpisodeHandler {
    private final LiveModerationSettingsStore settingsStore;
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

    public EpisodeHandler(LiveModerationSettingsStore settingsStore, ServerChatWindow window, FlaggedSpeech flaggedSpeech,
                          PendingFlags pendingFlags, RaidDetector raids, DegradationLadder ladder, LiveEscalator escalator,
                          LiveOutcomeWriter writer, LiveAlerts alerts, LiveCalibration calibration, ReadinessCalculator readiness,
                          AIModerationSettingsService aiSettings, AiPunishmentEligibility eligibility, PunishmentTypeService punishmentTypes,
                          LiveContextCapture contextCapture, InstanceContext instanceContext) {
        this.settingsStore = settingsStore;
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

    EpisodeRoute route(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        if (!settings.opensEpisodes(candidate.source())) {
            return new EpisodeRoute.Ended(EpisodeEnd.SETTLED);
        }
        Set<LiveAlertKind> matched = matchedAlerts(settings, candidate);
        try {
            return route(settings, candidate, matched, now);
        } catch (RuntimeException failed) {
            alert(matched, candidate, Optional.empty());
            throw failed;
        }
    }

    private EpisodeRoute route(LiveModerationSettings settings, EpisodeCandidate candidate, Set<LiveAlertKind> matched, Instant now) {
        if (!candidate.quotable()) {
            return countedOnly(candidate, matched);
        }
        LadderState state = ladder.current(settings.escalation().limits());
        if (!state.tickets()) {
            directTarget(settings, candidate).or(() -> candidate.strongest().map(LiveSignal::target)).ifPresent(pendingFlags::count);
            alert(matched, candidate, Optional.empty());
            return new EpisodeRoute.Ended(EpisodeEnd.SETTLED);
        }
        return switch (raidStanding(candidate, matched, now)) {
            case WAITING -> new EpisodeRoute.Deferred();
            case COLLAPSED -> countedOnly(candidate, matched);
            case NONE, LEAD -> judge(settings, state, candidate, matched, now);
        };
    }

    private EpisodeRoute countedOnly(EpisodeCandidate candidate, Set<LiveAlertKind> matched) {
        countStrongest(candidate);
        alert(matched, candidate, Optional.empty());
        return new EpisodeRoute.Ended(EpisodeEnd.SETTLED);
    }

    private EpisodeRoute judge(LiveModerationSettings settings, LadderState state, EpisodeCandidate candidate, Set<LiveAlertKind> matched,
                               Instant now) {
        PendingEscalation pending = new PendingEscalation(candidate, contextOf(settings, candidate, now), matched,
            calibration.fingerprint(settings, candidate.source()));
        if (settings.escalation().enabled() && state.escalates(candidate.severity()) && escalator.available()) {
            return new EpisodeRoute.Escalate(pending);
        }
        return new EpisodeRoute.Ended(conclude(pending, Optional.empty()));
    }

    private RaidDetector.Collapse raidStanding(EpisodeCandidate candidate, Set<LiveAlertKind> matched, Instant now) {
        return switch (candidate.source()) {
            case CHAT -> {
                boolean exempt = candidate.severity() >= LadderState.SEVERE || !matched.isEmpty();
                List<String> lines = candidate.signals().stream()
                    .map(signal -> RaidDetector.normalized(signal.line().text()))
                    .distinct()
                    .toList();
                yield raids.collapse(candidate.serverName(), candidate.playerId(), lines, exempt, now);
            }
            case VOICE -> RaidDetector.Collapse.NONE;
        };
    }

    void settleRaid(EpisodeCandidate candidate, EpisodeEnd end) {
        switch (candidate.source()) {
            case CHAT -> raids.settled(candidate.serverName(), candidate.playerId(), end == EpisodeEnd.RECORDED);
            case VOICE -> {
            }
        }
    }

    private List<WindowLine> contextOf(LiveModerationSettings settings, EpisodeCandidate candidate, Instant now) {
        return switch (candidate.source()) {
            case CHAT -> window.contextFor(candidate.serverName(), candidate.playerId(), candidate.username(), now,
                settings.escalation().contextLines(), Duration.ofSeconds(settings.escalation().contextSeconds()));
            case VOICE -> flaggedSpeech.linesAround(candidate, settings.escalation().contextLines());
        };
    }

    List<Optional<LiveVerdict>> escalate(List<PendingEscalation> batch) {
        List<Optional<LiveVerdict>> unanswered = Collections.nCopies(batch.size(), Optional.empty());
        if (!escalator.awaitReports()) {
            return unanswered;
        }
        LiveModerationSettings settings = settingsStore.current();
        if (!settings.opensEpisodes(batch.getFirst().candidate().source()) || !settings.escalation().enabled()) {
            return unanswered;
        }
        Server server = instanceContext.instance();
        List<AIPunishmentConfig> offered = eligibility.offered(server, aiSettings.getAIModerationSettings(server));
        List<ReportEvidence> evidence = batch.stream().map(PendingEscalation::evidence).toList();
        return escalator.escalate(evidence, offered, settings.escalation().limits());
    }

    EpisodeEnd conclude(PendingEscalation pending, Optional<LiveVerdict> verdict) {
        Optional<String> ticketId = Optional.empty();
        try {
            Conclusion conclusion = concluded(settingsStore.current(), pending, verdict);
            ticketId = conclusion.ticketId();
            return conclusion.end();
        } finally {
            alert(pending.alerts(), pending.candidate(), ticketId);
        }
    }

    private Conclusion concluded(LiveModerationSettings settings, PendingEscalation pending, Optional<LiveVerdict> verdict) {
        if (!settings.opensEpisodes(pending.candidate().source())) {
            return Conclusion.without(EpisodeEnd.SETTLED);
        }
        if (verdict.isPresent()) {
            if (!verdict.get().violation()) {
                return Conclusion.without(EpisodeEnd.SETTLED);
            }
            String target = verdict.get().outcomeTarget().orElseThrow();
            return record(settings, pending, target, verdict.get().verdict().result(), automatedMute(settings, pending, verdict.get(), target));
        }
        Optional<String> direct = directTarget(settings, pending.candidate());
        if (direct.isEmpty()) {
            countStrongest(pending.candidate());
            return Conclusion.without(EpisodeEnd.UNANSWERED);
        }
        return record(settings, pending, direct.get(), null, null);
    }

    private Conclusion record(LiveModerationSettings settings, PendingEscalation pending, String target, @Nullable AIAnalysisResult verdict,
                              EpisodeDraft.@Nullable AutomatedMute act) {
        EpisodeCandidate candidate = pending.candidate();
        EpisodeWrite written = writer.record(new EpisodeDraft(candidate.playerId(), candidate.minecraftUuid(), candidate.username(),
            target, candidate.source(), evidenceOf(pending), verdict, pending.fingerprint(), act),
            settings.outcomes().automodTicketsPerDay());
        if (written.result() == EpisodeWrite.Result.TICKET_LIMIT) {
            pendingFlags.count(target);
        }
        String ticketId = written.ticketId();
        if (ticketId == null) {
            return Conclusion.without(EpisodeEnd.SETTLED);
        }
        if (candidate.source() == EpisodeSource.VOICE) {
            contextCapture.request(candidate.minecraftUuid(), ticketId);
        }
        return new Conclusion(EpisodeEnd.RECORDED, Optional.of(ticketId));
    }

    private EpisodeDraft.@Nullable AutomatedMute automatedMute(LiveModerationSettings settings, PendingEscalation pending,
                                                               LiveVerdict verdict, String target) {
        EpisodeCandidate candidate = pending.candidate();
        if (candidate.source() != EpisodeSource.CHAT) {
            return null;
        }
        AIAnalysisResult result = verdict.verdict().result();
        AIAnalysisResult.SuggestedAction suggestion = result.getSuggestedAction();
        OptionalInt minutes = settings.actMinutes(target);
        if (suggestion == null || minutes.isEmpty()
            || !calibration.fingerprint(settings, candidate.source()).equals(pending.fingerprint())) {
            return null;
        }
        Server server = instanceContext.instance();
        AIModerationSettings ai = aiSettings.getAIModerationSettings(server);
        if (!AutomatedActionRule.permits(verdict.verdict(), ai) || !readiness.of(target, pending.fingerprint()).ready()) {
            return null;
        }
        int ordinal = suggestion.getPunishmentTypeId();
        boolean mute = punishmentTypes.getPunishmentTypeByOrdinal(server, ordinal).filter(PunishmentType::producesMutes).isPresent();
        if (!mute || !eligibility.accepts(server, ai, ordinal, suggestion.getSeverity())) {
            return null;
        }
        Instant offenceAt = verdict.verdict().newestSubjectQuoteAt().orElseGet(candidate::newestSignalAt);
        return new EpisodeDraft.AutomatedMute(ordinal, suggestion.getSeverity(), minutes.getAsInt(), result.getAnalysis(), offenceAt);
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
        return settings.outcomes().alerts().stream().filter(candidate.alertKinds()::contains).collect(Collectors.toUnmodifiableSet());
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
            return EpisodeEvidence.chat(line.chatLogId(), line.username(), line.evidenceText(), line.sentAt(), serverName, bySubject);
        }
        return EpisodeEvidence.voice(new EpisodeEvidence.SpokenQuote(spoken.keptClipId(), spoken.speakerUuid(), spoken.lineKey()),
            line.sentAt(), serverName, bySubject);
    }

    private record Conclusion(EpisodeEnd end, Optional<String> ticketId) {
        static Conclusion without(EpisodeEnd end) {
            return new Conclusion(end, Optional.empty());
        }
    }
}
