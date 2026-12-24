package gg.modl.backend.ai.service;

import gg.modl.backend.ai.analysis.AnalysisRound;
import gg.modl.backend.ai.analysis.ModerationVerdict;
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
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.player.service.PunishmentModificationAuthorizer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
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
    static final Duration ANALYSIS_DEADLINE = Duration.ofMinutes(2);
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
    private final IssuerNameResolver issuerNameResolver;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final ConcurrentHashMap<String, Run> inFlight = new ConcurrentHashMap<>();

    @Async
    public void analyzeTicketAsync(Server server, String ticketId) {
        if (inFlight.compute(ticketId, (id, run) -> run == null ? Run.RUNNING : Run.RERUN) != Run.RUNNING) {
            return;
        }
        try {
            do {
                analyzeOnce(server, ticketId);
            } while (rerunRequested(ticketId));
        } catch (RuntimeException e) {
            inFlight.remove(ticketId);
            throw e;
        }
    }

    private boolean rerunRequested(String ticketId) {
        return inFlight.compute(ticketId, (id, run) -> run == Run.RERUN ? Run.RUNNING : null) != null;
    }

    private enum Run {
        RUNNING,
        RERUN
    }

    private void analyzeOnce(Server server, String ticketId) {
        Optional<Analysis> queued = prepare(server, ticketId);
        if (queued.isEmpty()) {
            return;
        }
        try (ReportAnalysisPriority.Claim ignored = priority.claim()) {
            analyze(server, ticketId, queued.get());
        }
    }

    private void analyze(Server server, String ticketId, Analysis queued) {
        AiUsageGuard.Admission admission = usageGuard.admit(queued.reporterUuid(), queued.limits());
        if (admission.refusal() != null) {
            skipped(ticketId, queued.connection(), admission.refusal());
            return;
        }
        if (admission.admitted().isEmpty()) {
            log.debug("Skipping AI analysis of ticket {}: AI analysis is paused", ticketId);
            return;
        }
        try (AiUsageGuard.Admitted ignored = admission.admitted().get()) {
            prepare(server, ticketId).ifPresent(analysis -> run(server, ticketId, analysis));
        }
    }

    private void run(Server server, String ticketId, Analysis analysis) {
        AiConnection connection = analysis.connection();
        AiOutcome outcome = completer.complete(connection, analysis.request(), AiDeadline.after(ANALYSIS_DEADLINE),
            usageGuard.meteredSends(analysis.limits()));
        switch (outcome) {
            case AiOutcome.Failed failed -> failed(ticketId, connection, failed);
            case AiOutcome.Completed completed -> completed(server, ticketId, analysis, completed);
        }
    }

    private void completed(Server server, String ticketId, Analysis analysis, AiOutcome.Completed completed) {
        Optional<ModerationVerdict> result = responseParser.parse(completed.text(), analysis.typeIds(), analysis.evidence(),
            clock.instant());
        if (result.isEmpty()) {
            runtime.recordFailure(AiFailureKind.INVALID_RESPONSE);
            log.info("AI analysis of ticket {} failed: provider {}, kind {}", ticketId, analysis.connection().provider().id(),
                AiFailureKind.INVALID_RESPONSE);
            return;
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
    }

    private void failed(String ticketId, AiConnection connection, AiOutcome.Failed failed) {
        runtime.recordFailure(failed.failure().kind());
        log.info("AI analysis of ticket {} failed: provider {}, kind {}, status {}", ticketId, connection.provider().id(),
            failed.failure().kind(), failed.failure().status());
    }

    private void skipped(String ticketId, AiConnection connection, AiFailureKind refusal) {
        runtime.recordFailure(refusal);
        log.info("AI analysis of ticket {} skipped: provider {}, kind {}", ticketId, connection.provider().id(), refusal);
    }

    private Optional<Analysis> prepare(Server server, String ticketId) {
        AiConnectionState state = connections.state();
        Optional<AiConnection> connection = state.ready();
        if (connection.isEmpty()) {
            return Optional.empty();
        }
        AIModerationSettings settings = moderationSettings.getAIModerationSettings(server);
        List<AIPunishmentConfig> offered = settings.isEnableAIReview() ? eligibility.offered(server, settings) : List.of();
        if (offered.isEmpty()) {
            return Optional.empty();
        }
        Optional<Ticket> found = unitOfWork.read(() -> ticketRepository.findById(ticketId)
                .filter(ticket -> automodTickets.automodAmong(List.of(ticket)).isEmpty()))
            .filter(ticket -> ticket.getType() != null && ticket.getType().isReport() && !ticket.isClosed());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Ticket ticket = found.get();
        ReportVoice voice = settings.isAnalyzeVoiceReports() ? voiceLoader.load(ticketId) : ReportVoice.NONE;
        ReportEvidence evidence = evidenceAssembler.assemble(ticket, ticket.getType() == TicketCategory.CHAT, voice);
        AnalysisRound round = AnalysisRound.decide(ticket, voice, evidence, clock.instant());
        if (!round.runs()) {
            log.debug("Skipping AI analysis of ticket {}: {}", ticketId, round.kind());
            return Optional.empty();
        }
        ModerationPromptBuilder.ModerationPrompt prompt = promptBuilder.buildModerationPrompt(evidence, offered);
        AiUsageLimits limits = state.limits();
        AiCompletionRequest request = new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
            ModerationSchema.forTypes(prompt.typeIds()), limits.maxOutputTokens());
        return Optional.of(new Analysis(connection.get(), request, prompt.typeIds(), prompt.evidence(), limits,
            ticket.getCreatorUuid(), voice.transcribedTracks(), round.replacing()));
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
        UUID playerUuid = AiAnalysisWriter.playerUuid(ticket.getReportedPlayerUuid())
            .orElseThrow(() -> new ConflictException("No valid reported player UUID", SUGGESTION_PLAYER_INVALID));
        if (!writer.accepts(server, moderationSettings.getAIModerationSettings(server), suggestion)) {
            throw new ConflictException("The suggested punishment type is not an enabled AI punishment type with configured lengths",
                SUGGESTION_TYPE_INELIGIBLE);
        }
        punishmentLifecycleService.validatePunishmentPermission(server, actingEmail, suggestion.getPunishmentTypeId());
        PunishmentIssuer issuer = issuerNameResolver.panelIssuer(server, actingEmail);
        String punishmentId = writer.applyAndClose(server, ticket, analysis.withAppliedBy(issuer.name()), suggestion, playerUuid,
            issuer);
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
        } else {
            requireUnhandled(analysis);
            decisions.suggestionDecided(ticketId, null, AiDecision.DISMISSED, issuer);
        }
        Ticket current = requireTicket(ticketId);
        ticketRepository.updateHeader(ticketId, current.getVersion(), TicketHeaderPatch.builder()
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

    private record Analysis(AiConnection connection, AiCompletionRequest request, List<String> typeIds, ReportEvidence evidence,
                            AiUsageLimits limits, @Nullable String reporterUuid, Set<String> transcribedTracks,
                            @Nullable Instant replacing) {
    }
}
