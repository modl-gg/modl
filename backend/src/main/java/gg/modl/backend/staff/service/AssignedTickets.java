package gg.modl.backend.staff.service;

import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssignedTickets {
    private final TicketRepository ticketRepository;
    private final TicketPanelInvalidation ticketPanelInvalidation;

    void rename(Server server, Staff staff, String newUsername) {
        if (keepsAssignments(staff, newUsername)) {
            return;
        }
        ticketRepository.renameAssignees(Map.of(StaffNameKey.of(staff.getUsername()), StaffNameKey.of(newUsername)));
        ticketPanelInvalidation.afterCommit(server);
    }

    void release(Server server, Staff staff) {
        ticketRepository.releaseAssignee(StaffNameKey.of(staff.getUsername()));
        ticketPanelInvalidation.afterCommit(server);
    }

    void requireRenamed(Staff found, Staff locked, String newUsername) {
        requireSameName(found, locked);
        if (!keepsAssignments(found, newUsername)) {
            requireNoneLeft(found);
        }
    }

    void requireReleased(Staff found, Staff locked) {
        requireSameName(found, locked);
        requireNoneLeft(found);
    }

    private static void requireSameName(Staff found, Staff locked) {
        if (!keepsAssignments(found, locked.getUsername())) {
            throw new ConcurrentUpdateException("The staff member was renamed while their tickets changed");
        }
    }

    private void requireNoneLeft(Staff found) {
        if (ticketRepository.isAssignee(StaffNameKey.of(found.getUsername()))) {
            throw new ConcurrentUpdateException("The staff member was assigned to a ticket while their tickets changed");
        }
    }

    private static boolean keepsAssignments(Staff staff, String username) {
        return StaffNameKey.of(staff.getUsername()).equals(StaffNameKey.of(username));
    }
}
