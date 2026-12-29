package gg.modl.backend.ai.service;

import gg.modl.backend.ai.analysis.AnalysisAttempt;
import gg.modl.backend.ai.analysis.AnalysisRound;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportAnalysisAttempts;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.ReportEvidenceAssembler;
import gg.modl.backend.ai.analysis.ReportVoice;
import gg.modl.backend.ai.analysis.ReportVoiceLoader;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiConnections;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.prompt.ModerationSchema;
import gg.modl.backend.ai.usage.AiRuntimeState;
import gg.modl.backend.ai.usage.AiUsageGuard;
import gg.modl.backend.ai.usage.ReportAnalysisPriority;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ai.settings.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.AutomodTicketIndex;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AITicketAnalysisService {
    public static final Duration ANALYSIS_DEADLINE = Duration.ofMinutes(2);
    static final String TICKET_NOT_FOUND = "TICKET_NOT_FOUND";
    static final String TICKET_CLOSED = "TICKET_CLOSED";
    static final String SUGGESTION_MISSING = "AI_SUGGESTION_MISSING";
    static final String SUGGESTION_HANDLED = "AI_SUGGESTION_HANDLED";
    static final String SUGGESTION_PLAYER_INVALID = "AI_SUGGESTION_PLAYER_INVALID";
    static final String SUGGESTION_TYPE_INELIGIBLE = "AI_SUGGESTION_TYPE_INELIGIBLE";
    static final String DISMISSED_AUTOMATED_REASON = "AI suggestion dismissed";

    private final AiConnections connections;
    private final AiCompleter completer;
    private final AiUsageGuard usageGuard;
    private final AiRuntimeState runtime;
    private final ReportAnalysisPriority priority;
    private final AIModerationSettingsService moderationSettings;
    private final AiPunishmentEligibility eligibility;
    private final ReportEvidenceAssembler evidenceAssembler;
    private final ReportVoiceLoader voiceLoader;
    private final ModerationPromptBuilder promptBuilder;
    private final AiAnalysisResponseParser responseParser;
    private final AiAnalysisWriter writer;
    private final TicketRepository ticketRepository;
    private final AutomodTicketIndex automodTickets;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final PunishmentModificationAuthorizer modificationAuthorizer;
    private final AiDecisions decisions;
    private final ReportAnalysisAttempts attempts;
    private final IssuerNameResolver issuerNameResolver;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final ConcurrentHashMap<String, Run> inFlight = new ConcurrentHashMap<>();

    @Async
    public void analyzeTicketAsync(Server server, String ticketId) {
        if (inFlight.compute(ticketId, (id, run) -> run == null ? Run.RUNNING : Run.RERUN) == Run.RUNNING) {
            analyzeWhileRequested(server, ticketId);
        }
    }

    @Async
    public void retryAsync(Server server, String ticketId) {
        if (inFlight.putIfAbsent(ticketId, Run.RUNNING) == null) {
            analyzeWhileRequested(server, ticketId);
        }
    }

    public boolean acceptsWork(Server server) {
        AiConnectionState state = connections.state();
        return state.ready().isPresent() && !offered(server, moderationSettings.getAIModerationSettings(server)).isEmpty()
            && runtime.acceptsWork(state.limits());
    }

    private void analyzeWhileRequested(Server server, String ticketId) {
        boolean finished = false;
        try {
            do {
                attempts.record(ticketId, attempt(server, ticketId));
            } while (rerunRequested(ticketId));
            finished = true;
        } finally {
            if (!finished) {
                inFlight.remove(ticketId);
            }
        }
    }

    private AnalysisAttempt attempt(Server server, String ticketId) {
        try {
            return analyzeOnce(server, ticketId);
        } catch (RuntimeException failed) {
            log.warn("AI analysis of ticket {} failed", ticketId, failed);
            return AnalysisAttempt.FAILED;
        }
    }

    private boolean rerunRequested(String ticketId) {
        return inFlight.compute(ticketId, (id, run) -> run == Run.RERUN ? Run.RUNNING : null) != null;
    }

    private enum Run {
        RUNNING,
        RERUN
    }

    private AnalysisAttempt analyzeOnce(Server server, String ticketId) {
        return switch (prepare(server, ticketId)) {
            case Unprepared unprepared -> unprepared.attempt();
            case Analysis queued -> analyze(server, ticketId, queued);
        };
    }

    private AnalysisAttempt analyze(Server server, String ticketId, Analysis queued) {
        AiUsageGuard.Admission admission = usageGuard.admit(queued.reporterUuid(), ticketId, queued.limits());
        if (admission.admitted().isEmpty()) {
            return skipped(ticketId, queued.connection(), admission.refusal());
        }
        try (AiUsageGuard.Admitted ignored = admission.admitted().get(); ReportAnalysisPriority.Claim unusedClaim = priority.claim()) {
            return switch (prepare(server, ticketId)) {
                case Unprepared unprepared -> unprepared.attempt();
                case Analysis analysis -> run(server, ticketId, analysis);
            };
        }
    }

    private AnalysisAttempt run(Server server, String ticketId, Analysis analysis) {
        AiConnection connection = analysis.connection();
        AiOutcome outcome = completer.complete(connection, analysis.request(), AiDeadline.after(ANALYSIS_DEADLINE),
            usageGuard.meteredSends(analysis.limits()));
        return switch (outcome) {
            case AiOutcome.Failed failed -> failed(ticketId, connection, failed);
            case AiOutcome.Completed completed -> completed(server, ticketId, analysis, completed);
        };
    }

    private AnalysisAttempt completed(Server server, String ticketId, Analysis analysis, AiOutcome.Completed completed) {
        Optional<ModerationVerdict> result = responseParser.parse(completed.text(), analysis.typeIds(), analysis.evidence(),
            clock.instant());
        if (result.isEmpty()) {
            runtime.recordFailure(AiFailureKind.INVALID_RESPONSE);
            log.info("AI analysis of ticket {} failed: provider {}, kind {}", ticketId, analysis.connection().provider().id(),
                AiFailureKind.INVALID_RESPONSE);
            return AnalysisAttempt.after(AiFailureKind.INVALID_RESPONSE);
        }
        runtime.recordSuccess();
        if (!completed.shape().equals(analysis.connection().shape())) {
            connections.recordShape(analysis.connection(), completed.shape(), null);
        }
        ModerationVerdict verdict = result.get();
        AIAnalysisResult tracked = verdict.result().toBuilder()
            .transcribedTracks(List.copyOf(analysis.transcribedTracks()))
            .revised(analysis.replacing() != null)
            .build();
        writer.record(server, ticketId, new ModerationVerdict(tracked, verdict.quotedLines(), verdict.evidence()), analysis.replacing());
        return AnalysisAttempt.SETTLED;
    }

    private AnalysisAttempt failed(String ticketId, AiConnection connection, AiOutcome.Failed failed) {
        AiFailureKind kind = failed.failure().kind();
        runtime.recordFailure(kind);
        log.info("AI analysis of ticket {} failed: provider {}, kind {}, status {}", ticketId, connection.provider().id(), kind,
            failed.failure().status());
        return AnalysisAttempt.after(kind);
    }

    private AnalysisAttempt skipped(String ticketId, AiConnection connection, @Nullable AiFailureKind refusal) {
        if (refusal == null) {
            log.info("AI analysis of ticket {} skipped: provider {}, paused after failures", ticketId, connection.provider().id());
            return AnalysisAttempt.DEFERRED;
        }
        runtime.recordFailure(refusal);
        log.info("AI analysis of ticket {} skipped: provider {}, kind {}", ticketId, connection.provider().id(), refusal);
        return AnalysisAttempt.after(refusal);
    }

    private Preparation prepare(Server server, String ticketId) {
        AiConnectionState state = connections.state();
        Optional<AiConnection> connection = state.ready();
        if (connection.isEmpty()) {
            return Unprepared.DEFERRED;
        }
        AIModerationSettings settings = moderationSettings.getAIModerationSettings(server);
        List<AIPunishmentConfig> offered = offered(server, settings);
        if (offered.isEmpty()) {
            return Unprepared.DEFERRED;
        }
        Optional<Ticket> found = unitOfWork.read(() -> ticketRepository.findById(ticketId)
                .filter(ticket -> automodTickets.automodAmong(List.of(ticket)).isEmpty()))
            .filter(ticket -> ticket.getType().isReport() && !ticket.isClosed());
        if (found.isEmpty()) {
            return Unprepared.SETTLED;
        }
        Ticket ticket = found.get();
        ReportVoice voice = settings.isAnalyzeVoiceReports() ? voiceLoader.load(ticketId) : ReportVoice.NONE;
        ReportEvidence evidence = evidenceAssembler.assemble(ticket, ticket.getType() == TicketCategory.CHAT, voice);
        AnalysisRound round = AnalysisRound.decide(ticket, voice, evidence, clock.instant());
        if (!round.runs()) {
            log.debug("Skipping AI analysis of ticket {}: {}", ticketId, round.kind());
            return round.kind() == AnalysisRound.Kind.WAIT ? Unprepared.DEFERRED : Unprepared.SETTLED;
        }
        ModerationPromptBuilder.ModerationPrompt prompt = promptBuilder.buildModerationPrompt(evidence, offered);
        AiUsageLimits limits = state.limits();
        AiCompletionRequest request = new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
            ModerationSchema.forTypes(prompt.typeIds()), limits.maxOutputTokens());
        return new Analysis(connection.get(), request, prompt.typeIds(), prompt.evidence(), limits,
            ticket.getCreatorUuid(), voice.transcribedTracks(), round.replacing());
    }

    private List<AIPunishmentConfig> offered(Server server, AIModerationSettings settings) {
        return settings.isEnableAIReview() ? eligibility.offered(server, settings) : List.of();
    }

    public void applyAISuggestion(Server server, String ticketId, String actingEmail) {
        changeAuthorizer.requirePermitted(server, actingEmail, EnumSet.of(TicketChange.STATUS));
        unitOfWork.write(() -> applySuggestion(server, ticketId, actingEmail));
    }

    private void applySuggestion(Server server, String ticketId, String actingEmail) {
        Ticket ticket = requireTicket(ticketId);
        AIAnalysisResult analysis = ticket.getAiAnalysis();
        AIAnalysisResult.SuggestedAction suggestion = analysis == null ? null : analysis.getSuggestedAction();
        if (analysis == null || suggestion == null) {
            throw new ConflictException("No AI suggestion to apply", SUGGESTION_MISSING);
        }
        requireUnhandled(analysis);
        if (ticket.isClosed()) {
            throw new ConflictException("Ticket already closed", TICKET_CLOSED);
        }
        UUID playerUuid = UuidUtils.parse(ticket.getReportedPlayerUuid())
            .orElseThrow(() -> new ConflictException("No valid reported player UUID", SUGGESTION_PLAYER_INVALID));
        if (!writer.accepts(server, moderationSettings.getAIModerationSettings(server), suggestion)) {
            throw new ConflictException("The suggested punishment type is not an enabled AI punishment type with configured lengths",
                SUGGESTION_TYPE_INELIGIBLE);
        }
        PunishmentIssuer issuer = issuerNameResolver.panelIssuer(server, actingEmail);
        String punishmentId = writer.applySuggestion(server, ticket, analysis.withAppliedBy(issuer.name()), suggestion, playerUuid,
            issuer, actingEmail);
        decisions.suggestionDecided(ticketId, punishmentId, AiDecision.APPLIED, issuer);
    }

    public void dismissAISuggestion(Server server, String ticketId, String actingEmail) {
        changeAuthorizer.requirePermitted(server, actingEmail, EnumSet.of(TicketChange.DETAILS));
        unitOfWork.write(() -> dismiss(server, ticketId, actingEmail));
    }

    private void dismiss(Server server, String ticketId, String actingEmail) {
        Ticket ticket = requireTicket(ticketId);
        AIAnalysisResult analysis = ticket.getAiAnalysis();
        if (analysis == null) {
            throw new ConflictException("No AI analysis to dismiss", SUGGESTION_MISSING);
        }
        PunishmentIssuer issuer = issuerNameResolver.panelIssuer(server, actingEmail);
        String automatedPunishmentId = analysis.getPunishmentId();
        if (analysis.awaitsAutomatedReview() && automatedPunishmentId != null) {
            pardonAutomated(server, automatedPunishmentId, actingEmail, issuer);
            storeDismissal(requireTicketAwaitingReview(ticketId, automatedPunishmentId));
            return;
        }
        requireUnhandled(analysis);
        decisions.suggestionDecided(ticketId, null, AiDecision.DISMISSED, issuer);
        storeDismissal(ticket);
    }

    private Ticket requireTicketAwaitingReview(String ticketId, String punishmentId) {
        Ticket ticket = requireTicket(ticketId);
        AIAnalysisResult analysis = ticket.getAiAnalysis();
        if (analysis == null || !analysis.awaitsAutomatedReview() || !punishmentId.equals(analysis.getPunishmentId())) {
            throw new ConflictException("AI suggestion already handled", SUGGESTION_HANDLED);
        }
        return ticket;
    }

    private void storeDismissal(Ticket ticket) {
        AIAnalysisResult analysis = Objects.requireNonNull(ticket.getAiAnalysis());
        ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(clock.instant())
            .aiAnalysis(analysis.asDismissed())
            .build());
    }

    private void pardonAutomated(Server server, String punishmentId, String actingEmail, PunishmentIssuer issuer) {
        boolean awaiting = punishmentRepository.findById(punishmentId)
            .map(PunishmentRecord::punishment)
            .filter(Punishment::awaitsConfirmation)
            .isPresent();
        if (!awaiting) {
            throw new ConflictException("AI suggestion already handled", SUGGESTION_HANDLED);
        }
        modificationAuthorizer.requireMayPardon(server, actingEmail);
        punishmentLifecycleService.pardonPunishment(server, punishmentId, issuer.name(), issuer.id(), DISMISSED_AUTOMATED_REASON, null);
    }

    private Ticket requireTicket(String ticketId) {
        return ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("Ticket not found", TICKET_NOT_FOUND));
    }

    private static void requireUnhandled(AIAnalysisResult analysis) {
        if (analysis.isHandled()) {
            throw new ConflictException("AI suggestion already handled", SUGGESTION_HANDLED);
        }
    }

    private sealed interface Preparation {
    }

    private record Unprepared(AnalysisAttempt attempt) implements Preparation {
        private static final Unprepared SETTLED = new Unprepared(AnalysisAttempt.SETTLED);
        private static final Unprepared DEFERRED = new Unprepared(AnalysisAttempt.DEFERRED);
    }

    private record Analysis(AiConnection connection, AiCompletionRequest request, List<String> typeIds, ReportEvidence evidence,
                            AiUsageLimits limits, @Nullable String reporterUuid, Set<String> transcribedTracks,
                            @Nullable Instant replacing) implements Preparation {
    }
}
