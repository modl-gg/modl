package gg.modl.backend.ticket.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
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

    public Optional<Ticket> closeForAction(Server server, String ticketId, TicketReply reply) {
        return unitOfWork.write(() -> ticketRepository.findById(ticketId)
            .flatMap(ticket -> close(server, ticket, reply, Map.of())));
    }

    public Optional<Ticket> close(Server server, Ticket loaded, TicketReply reply, Map<String, Object> dataChanges) {
        return unitOfWork.write(() -> {
            if (isClosed(loaded)) {
                return Optional.empty();
            }
            String ticketId = loaded.getId();
            Instant now = clock.instant();
            ticketRepository.updateHeader(ticketId, loaded.getVersion(), TicketLifecycle
                .change(loaded.getType(), loaded.getAppealWorkflowStatus(), TicketStatus.CLOSED, now)
                .data(dataChanges.isEmpty() ? null : merged(loaded.getData(), dataChanges))
                .build());
            TicketReply stored = replyAppender.appendToDecidedTicket(ticketId, reply, now);
            Ticket closed = ticketRepository.findById(ticketId).orElseThrow();
            panelInvalidation.afterCommit(server, ticketId);
            unitOfWork.afterCommit(() -> {
                notificationService.notifyTicketReply(server, closed, stored);
                notificationService.notifyTicketClosed(server, closed);
            });
            return Optional.of(closed);
        });
    }

    private static boolean isClosed(Ticket ticket) {
        return ticket.isLocked() || ticket.getStatus().isTerminal();
    }

    private static Map<String, Object> merged(@Nullable Map<String, Object> existing, Map<String, Object> changes) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (existing != null) {
            merged.putAll(existing);
        }
        merged.putAll(changes);
        return merged;
    }
}
