package gg.modl.backend.ticket.assignment;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketAssigneeReplacement {
    public static final String ASSIGNEE_NOT_STAFF = "TICKET_ASSIGNEE_NOT_STAFF";

    private final TicketRepository ticketRepository;
    private final AssigneeNames assigneeNames;

    public void replace(Server server, Collection<String> ticketIds, List<String> assignees, Instant now) {
        ticketRepository.lock(ticketIds);
        List<TicketSummary> tickets = ticketRepository.findSummaries(ticketIds);
        List<String> added = assignees.stream().filter(name -> isNewToAny(tickets, name)).toList();
        if (!assigneeNames.lockAll(server, added).containsAll(added)) {
            throw new ValidationException("Only staff members can be assigned to a ticket", ASSIGNEE_NOT_STAFF);
        }
        tickets.forEach(ticket -> ticketRepository.replaceAssignees(ticket.getId(), assignees, now));
    }

    private static boolean isNewToAny(List<TicketSummary> tickets, String name) {
        return tickets.stream().anyMatch(ticket -> !ticket.getAssignedTo().contains(name));
    }
}
