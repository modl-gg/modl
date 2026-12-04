package gg.modl.backend.ticket.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportCloser {
    private final TicketRepository ticketRepository;
    private final TicketReplyAppender replyAppender;
    private final TicketNotificationService notificationService;
    private final TicketPanelInvalidation panelInvalidation;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void closeForAction(Server server, String ticketId, TicketReply reply) {
        unitOfWork.write(() -> {
            Optional<Ticket> unlocked = ticketRepository.findById(ticketId).filter(ticket -> !ticket.isLocked());
            if (unlocked.isEmpty()) {
                return;
            }
            Ticket ticket = unlocked.get();
            Instant now = clock.instant();
            ticketRepository.updateHeader(ticketId, ticket.getVersion(),
                TicketLifecycle.change(ticket.getType(), ticket.getAppealWorkflowStatus(), TicketStatus.CLOSED, now).build());
            TicketReply stored = replyAppender.appendToDecidedTicket(ticketId, reply, now);
            panelInvalidation.afterCommit(server, ticketId);
            if (!ticket.getStatus().isTerminal()) {
                Ticket closed = ticketRepository.findById(ticketId).orElseThrow();
                unitOfWork.afterCommit(() -> {
                    notificationService.notifyTicketReply(server, closed, stored);
                    notificationService.notifyTicketClosed(server, closed);
                });
            }
        });
    }
}
