package gg.modl.backend.ticket.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.notification.TicketNotificationService;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AppealWorkflowTransitionService {
    public static final String APPEAL_IN_PROGRESS = "APPEAL_IN_PROGRESS";
    public static final String APPEAL_REPLY_NOT_SENT = "APPEAL_REPLY_NOT_SENT";
    public static final String APPEAL_NOT_LINKED = "APPEAL_NOT_LINKED";

    private final TicketRepository ticketRepository;
    private final PunishmentRepository punishmentRepository;
    private final TicketNotificationService notificationService;
    private final TicketMessages ticketMessages;
    private final TicketReplyAppender replyAppender;
    private final ReplyActions replyActions;
    private final TicketPanelInvalidation panelInvalidation;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void applyOutcomeForPunishment(Server server, String appealId, String punishmentId,
                                          AppealWorkflowStatus outcome, TicketAuthor author, @Nullable AddReplyRequest reply) {
        unitOfWork.write(() -> {
            Ticket appeal = ticketRepository.findById(appealId)
                .filter(ticket -> ticket.getType() == TicketCategory.APPEAL)
                .filter(ticket -> isLinkedToPunishment(ticket, punishmentId))
                .orElse(null);
            if (appeal == null) {
                if (reply != null) {
                    throw new ConflictException("This punishment has no such appeal, so the reply was not sent",
                        APPEAL_NOT_LINKED);
                }
                return;
            }
            if (appeal.getAppealWorkflowStatus() == outcome) {
                if (reply != null) {
                    throw new ConflictException("The appeal already has this outcome, so the reply was not sent",
                        APPEAL_REPLY_NOT_SENT);
                }
                return;
            }
            requireReopenBeforeChangingTerminalStatus(appeal.getAppealWorkflowStatus(), outcome);
            if (reply != null) {
                replyActions.requireOffered(server, appeal.getType(), reply.action());
            }

            Instant now = clock.instant();
            TicketStatus lifecycleStatus = outcome.toTicketStatus();
            ticketRepository.updateHeader(appeal.getId(), appeal.getVersion(), TicketHeaderPatch.builder()
                .updatedAt(now)
                .appealWorkflowStatus(outcome)
                .status(lifecycleStatus)
                .locked(lifecycleStatus.isTerminal())
                .build());
            ticketRepository.appendReply(appeal.getId(), statusChangeReply(author, outcome, now), now);
            panelInvalidation.afterCommit(server, appeal.getId());
            TicketReply staffReply = reply == null ? null
                : replyAppender.appendToDecidedTicket(appeal.getId(), ticketMessages.staffReply(reply, now), now);

            boolean closes = !appeal.getStatus().isTerminal() && lifecycleStatus.isTerminal();
            if (staffReply == null && !closes) {
                return;
            }
            Ticket saved = ticketRepository.findById(appeal.getId()).orElseThrow();
            if (staffReply != null) {
                unitOfWork.afterCommit(() -> notificationService.notifyTicketReply(server, saved, staffReply));
            }
            if (closes) {
                unitOfWork.afterCommit(() -> notificationService.notifyTicketClosed(server, saved));
            }
        });
    }

    public void requireNoOtherAppealInProgress(String punishmentId, @Nullable String exceptAppealId) {
        requireNoneInProgress(ticketRepository.findAppealSummariesByPunishmentId(punishmentId).stream()
            .filter(existing -> !existing.getId().equals(exceptAppealId))
            .toList());
    }

    public static void requireNoneInProgress(List<TicketSummary> appeals) {
        if (appeals.stream().anyMatch(AppealWorkflowTransitionService::inProgress)) {
            throw new ConflictException("Another appeal for this punishment is already in progress", APPEAL_IN_PROGRESS);
        }
    }

    public static boolean inProgress(TicketSummary appeal) {
        return appeal.getAppealWorkflowStatus() == null || !appeal.getAppealWorkflowStatus().isTerminal();
    }

    public void requireReopenable(AppealTransition transition) {
        lockPunishmentsReopenedBy(List.of(transition));
        requireReopenableOnLockedPunishment(transition);
    }

    public void lockPunishmentsReopenedBy(Collection<AppealTransition> transitions) {
        List<String> punishmentIds = transitions.stream()
            .filter(AppealTransition::reopens)
            .map(AppealTransition::punishmentId)
            .filter(Objects::nonNull)
            .distinct()
            .sorted()
            .toList();
        if (!punishmentIds.isEmpty()) {
            punishmentRepository.lockAll(punishmentIds);
        }
    }

    public void requireReopenableOnLockedPunishment(AppealTransition transition) {
        String punishmentId = transition.punishmentId();
        if (transition.reopens() && punishmentId != null) {
            requireNoOtherAppealInProgress(punishmentId, transition.appealId());
        }
    }

    public void requireReopenBeforeChangingTerminalStatus(@Nullable AppealWorkflowStatus current,
                                                          @Nullable AppealWorkflowStatus requested) {
        if (current != null && requested != null
            && current.isDecision() && requested.isDecision() && requested != current) {
            throw new ConflictException("Appeal is already " + current.getDisplayName()
                + " and cannot be changed directly to " + requested.getDisplayName()
                + "; reopen the appeal first.");
        }
    }

    public TicketReply statusChangeReply(@Nullable TicketAuthor author, AppealWorkflowStatus outcome, Instant now) {
        return TicketMessages.systemReply(author, "Appeal status changed to " + outcome.getDisplayName() + ".",
            "APPEAL_STATUS_" + outcome.name(), now);
    }

    private static boolean isLinkedToPunishment(Ticket appeal, String punishmentId) {
        return punishmentId != null && appeal.appealedPunishmentId().filter(punishmentId::equals).isPresent();
    }
}
