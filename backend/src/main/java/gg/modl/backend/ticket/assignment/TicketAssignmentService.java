package gg.modl.backend.ticket.assignment;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import gg.modl.backend.ticket.service.TicketChange;
import gg.modl.backend.ticket.service.TicketChangeAuthorizer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketAssignmentService {
    private static final String NOT_FOUND_MESSAGE = "Ticket not found";
    private static final String NO_STAFF_NAME = "Only a staff member can be assigned to a ticket";
    private static final Set<TicketChange> ASSIGNMENT = Set.of(TicketChange.ASSIGNMENT);

    private final TicketRepository ticketRepository;
    private final AssigneeNames assigneeNames;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final PanelActionAuditor auditor;
    private final TicketPanelInvalidation panelInvalidation;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public List<AssignableStaff> assignableStaff(Server server) {
        return assigneeNames.all(server);
    }

    public List<String> assignSelf(Server server, String ticketId, String staffEmail) {
        return change(server, ticketId, staffEmail, ticketRepository::addAssignee);
    }

    public List<String> unassignSelf(Server server, String ticketId, String staffEmail) {
        return change(server, ticketId, staffEmail, ticketRepository::removeAssignee);
    }

    private List<String> change(Server server, String ticketId, String staffEmail, AssigneeChange change) {
        changeAuthorizer.requirePermitted(server, staffEmail, ASSIGNMENT);
        return unitOfWork.write(() -> {
            ticketRepository.lock(List.of(ticketId));
            String id = requireTicket(ticketId).getId();
            String name = assigneeNames.lock(server, staffEmail).orElseThrow(() -> new ForbiddenException(NO_STAFF_NAME));
            if (change.apply(id, name, clock.instant())) {
                auditor.recordStaffAction(server, staffEmail, "Updated ticket " + id + " (" + TicketChange.describe(ASSIGNMENT) + ")");
                panelInvalidation.afterCommit(server, id);
            }
            return requireTicket(id).getAssignedTo();
        });
    }

    private TicketSummary requireTicket(String ticketId) {
        return ticketRepository.findSummaries(List.of(ticketId)).stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND_MESSAGE));
    }

    @FunctionalInterface
    private interface AssigneeChange {
        boolean apply(String ticketId, String assignee, Instant now);
    }
}
