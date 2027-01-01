package gg.modl.backend.ai.service;

import gg.modl.backend.ai.analysis.AutomatedActionRule;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.decision.PunishedOffences;
import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiPunishmentEligibility;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.service.PunishmentDurationCap;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.ReportCloser;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AiAnalysisWriter {
    public static final String AI_MODERATOR = "AI Moderator";
    private static final String CLOSING_REPLY =
        "This report has been reviewed and appropriate action has been taken. Thank you for your report.";

    private final TicketRepository ticketRepository;
    private final AIModerationSettingsService moderationSettings;
    private final AiPunishmentEligibility eligibility;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final PunishmentTypeService punishmentTypeService;
    private final PlayerRepository playerRepository;
    private final PlayerPunishmentLock playerPunishmentLock;
    private final PunishedOffences punishedOffences;
    private final ReportCloser reportCloser;
    private final TicketPanelInvalidation panelInvalidation;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void record(Server server, String ticketId, ModerationVerdict verdict) {
        record(server, ticketId, verdict, null);
    }

    public void record(Server server, String ticketId, ModerationVerdict verdict, @Nullable Instant replacing) {
        try {
            unitOfWork.write(() -> store(server, ticketId, verdict, replacing, true));
        } catch (BaseApplicationException refused) {
            log.info("The automated action for ticket {} was refused ({}: {}); the AI suggestion is kept for human review", ticketId,
                refused.getMachineCode(), refused.getMessage());
            keepSuggestion(server, ticketId, verdict, replacing);
        } catch (IllegalStateException | IllegalArgumentException failed) {
            log.warn("The automated action for ticket {} failed; the AI suggestion is kept for human review", ticketId, failed);
            keepSuggestion(server, ticketId, verdict, replacing);
        }
    }

    private void keepSuggestion(Server server, String ticketId, ModerationVerdict verdict, @Nullable Instant replacing) {
        unitOfWork.write(() -> store(server, ticketId, verdict, replacing, false));
    }

    public boolean accepts(Server server, AIModerationSettings settings, AIAnalysisResult.SuggestedAction suggestion) {
        return eligibility.accepts(server, settings, suggestion.getPunishmentTypeId(), suggestion.getSeverity());
    }

    public String applySuggestion(Server server, Ticket ticket, AIAnalysisResult analysis, AIAnalysisResult.SuggestedAction suggestion,
                                  UUID playerUuid, PunishmentIssuer issuer, String actingEmail) {
        lockPlayer(playerUuid);
        return applyAndClose(server, ticket, analysis, suggestion, issuer,
            request -> punishmentLifecycleService.createSuggestedPunishment(server, playerUuid, actingEmail, request));
    }

    private Optional<Player> lockPlayer(UUID playerUuid) {
        Optional<Player> player = playerRepository.findByMinecraftUuid(playerUuid.toString());
        player.ifPresent(found -> playerPunishmentLock.lock(found.getId()));
        return player;
    }

    private String applyAndClose(Server server, Ticket ticket, AIAnalysisResult analysis, AIAnalysisResult.SuggestedAction suggestion,
                                 PunishmentIssuer issuer, Function<CreatePunishmentRequest, String> issue) {
        String reason = analysis.getAnalysis();
        Instant now = clock.instant();
        String ticketId = ticket.getId();
        ticketRepository.updateHeader(ticketId, ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(now)
            .aiAnalysis(analysis)
            .build());
        reportCloser.closeForAction(server, ticketId, TicketMessages.systemReply(TicketAuthor.of(issuer), CLOSING_REPLY, "Close", now));
        String punishmentId = issue.apply(new CreatePunishmentRequest(
            issuer.name(), issuer.id(), issuer.kind(), suggestion.getPunishmentTypeId(), null, null, List.of(ticket.getId()),
            suggestion.getSeverity(), null, null, reason, null));
        recordPunishment(ticketId, analysis, punishmentId);
        String typeName = punishmentTypeService.getPunishmentTypeName(server, suggestion.getPunishmentTypeId());
        TicketNote staffNote = TicketNote.builder()
            .text("AI Analysis by " + issuer.name() + ": " + typeName + " (" + suggestion.getSeverity() + "). Reason: " + reason)
            .issuerName(issuer.name())
            .issuerId(issuer.id())
            .date(now)
            .build();
        ticketRepository.appendNote(ticketId, staffNote, now);
        return punishmentId;
    }

    private void recordPunishment(String ticketId, AIAnalysisResult analysis, String punishmentId) {
        Ticket closed = ticketRepository.findById(ticketId).orElseThrow();
        ticketRepository.updateHeader(ticketId, closed.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(clock.instant())
            .aiAnalysis(analysis.withPunishment(punishmentId))
            .build());
    }

    private void store(Server server, String ticketId, ModerationVerdict verdict, @Nullable Instant replacing, boolean mayAct) {
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        if (ticket == null || !replaces(ticket.getAiAnalysis(), replacing) || (replacing != null && ticket.isClosed())) {
            return;
        }
        AIAnalysisResult analysis = verdict.result();
        Optional<UUID> target = UuidUtils.parse(ticket.getReportedPlayerUuid());
        Optional<AIAnalysisResult.SuggestedAction> automated = mayAct && target.isPresent()
            ? automatedAction(server, ticket, verdict)
            : Optional.empty();
        if (automated.isPresent() && !alreadyPunished(target.get(), ticket, verdict)) {
            applyAndClose(server, ticket, analysis.appliedAutomaticallyBy(AI_MODERATOR), automated.get(),
                PunishmentIssuer.automated(AI_MODERATOR), request -> punishmentLifecycleService.createAutomatedPunishment(server,
                    target.get(), request, PunishmentDurationCap.NONE));
            return;
        }
        ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(clock.instant())
            .aiAnalysis(analysis)
            .build());
        panelInvalidation.afterCommit(server, ticketId);
    }

    private boolean alreadyPunished(UUID target, Ticket ticket, ModerationVerdict verdict) {
        Instant offenceAt = verdict.newestSubjectQuoteAt().or(() -> Optional.ofNullable(ticket.getCreated())).orElseGet(clock::instant);
        return lockPlayer(target).filter(player -> punishedOffences.covers(player.getId(), offenceAt)).isPresent();
    }

    private static boolean replaces(@Nullable AIAnalysisResult existing, @Nullable Instant replacing) {
        if (replacing == null) {
            return existing == null;
        }
        return existing != null && existing.mayBeRevised() && replacing.equals(existing.getCreatedAt());
    }

    private Optional<AIAnalysisResult.SuggestedAction> automatedAction(Server server, Ticket ticket, ModerationVerdict verdict) {
        AIAnalysisResult.SuggestedAction suggestion = verdict.result().getSuggestedAction();
        if (suggestion == null || ticket.isClosed()) {
            return Optional.empty();
        }
        AIModerationSettings settings = moderationSettings.getAIModerationSettings(server);
        boolean accepted = settings.isEnableAIReview() && settings.isEnableAutomatedActions()
            && AutomatedActionRule.permits(verdict, settings) && accepts(server, settings, suggestion);
        return accepted ? Optional.of(suggestion) : Optional.empty();
    }
}
