package gg.modl.backend.ai.service;

import gg.modl.backend.ai.analysis.AutomatedActionRule;
import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.player.dto.request.CreatePunishmentRequest;
import gg.modl.backend.player.repository.PlayerPunishmentLock;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.AIModerationSettings;
import gg.modl.backend.settings.service.AIModerationSettingsService;
import gg.modl.backend.settings.service.AiPunishmentEligibility;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.ReportCloser;
import gg.modl.backend.ticket.service.TicketMessages;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
    private final ReportCloser reportCloser;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void record(Server server, String ticketId, ModerationVerdict verdict) {
        record(server, ticketId, verdict, null);
    }

    public void record(Server server, String ticketId, ModerationVerdict verdict, @Nullable Instant replacing) {
        try {
            unitOfWork.write(() -> store(server, ticketId, verdict, replacing, true));
        } catch (BaseApplicationException | IllegalStateException | IllegalArgumentException refused) {
            log.info("The automated action for ticket {} was refused; keeping the AI suggestion for human review", ticketId);
            unitOfWork.write(() -> store(server, ticketId, verdict, replacing, false));
        }
    }

    public boolean accepts(Server server, AIModerationSettings settings, AIAnalysisResult.SuggestedAction suggestion) {
        return eligibility.accepts(server, settings, suggestion.getPunishmentTypeId(), suggestion.getSeverity());
    }

    public String applyAndClose(Server server, Ticket ticket, AIAnalysisResult analysis, AIAnalysisResult.SuggestedAction suggestion,
                                UUID playerUuid, PunishmentIssuer issuer) {
        String reason = analysis.getAnalysis();
        playerRepository.findByMinecraftUuid(playerUuid.toString())
            .ifPresent(player -> playerPunishmentLock.lock(player.getId()));
        Instant now = clock.instant();
        String ticketId = ticket.getId();
        ticketRepository.updateHeader(ticketId, ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(now)
            .aiAnalysis(analysis)
            .build());
        reportCloser.closeForAction(server, ticketId, TicketMessages.systemReply(issuer.name(), CLOSING_REPLY, "Close", now));
        String punishmentId = punishmentLifecycleService.createAiPunishment(server, playerUuid, new CreatePunishmentRequest(
            issuer.name(), issuer.id(), issuer.kind(), suggestion.getPunishmentTypeId(), null, null, List.of(ticket.getId()),
            suggestion.getSeverity(), null, null, reason, null));
        recordPunishment(ticketId, analysis, punishmentId);
        String typeName = punishmentTypeService.getPunishmentTypeName(server, suggestion.getPunishmentTypeId());
        TicketNote staffNote = TicketNote.builder()
            .text("AI Analysis by " + issuer.name() + ": " + typeName + " (" + suggestion.getSeverity() + "). Reason: " + reason)
            .issuerName(issuer.name())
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

    public static Optional<UUID> playerUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private void store(Server server, String ticketId, ModerationVerdict verdict, @Nullable Instant replacing, boolean mayAct) {
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        if (ticket == null || !replaces(ticket.getAiAnalysis(), replacing) || (replacing != null && ticket.isClosed())) {
            return;
        }
        AIAnalysisResult analysis = verdict.result();
        Optional<UUID> target = playerUuid(ticket.getReportedPlayerUuid());
        Optional<AIAnalysisResult.SuggestedAction> automated = mayAct && target.isPresent()
            ? automatedAction(server, ticket, verdict)
            : Optional.empty();
        if (automated.isPresent()) {
            applyAndClose(server, ticket, analysis.appliedAutomaticallyBy(AI_MODERATOR), automated.get(), target.get(),
                PunishmentIssuer.automated(AI_MODERATOR));
            return;
        }
        ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(clock.instant())
            .aiAnalysis(analysis)
            .build());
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
